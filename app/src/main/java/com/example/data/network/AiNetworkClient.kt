package com.example.data.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.buildJsonArray
import io.ktor.client.plugins.ClientRequestException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.delay
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable data class OpenAiMessage(val role: String, val content: String)
@Serializable data class OpenAiRequest(val model: String, val messages: List<OpenAiMessage>, val temperature: Float, val max_tokens: Int? = null)
@Serializable data class OpenAiResponse(val choices: List<Choice>) {
    @Serializable data class Choice(val message: OpenAiMessage)
}

@Serializable data class GeminiPart(val text: String)
@Serializable data class GeminiContent(val role: String = "user", val parts: List<GeminiPart>)
@Serializable data class GeminiSystemInstruction(val parts: List<GeminiPart>)
@Serializable data class GeminiGenConfig(val temperature: Float, val responseMimeType: String? = null, val responseSchema: JsonObject? = null, val maxOutputTokens: Int? = null)
@Serializable data class GeminiRequest(val contents: List<GeminiContent>, val systemInstruction: GeminiSystemInstruction? = null, val generationConfig: GeminiGenConfig? = null)
@Serializable data class GeminiResponse(val candidates: List<Candidate>? = null) {
    @Serializable data class Candidate(val content: GeminiContent)
}

class AiNetworkClient(private val provider: String, private val apiKey: String, private val model: String, private val temperature: Float, private val featureName: String = "AI 1 - Blueprint") {
    private val jsonFormat = Json { ignoreUnknownKeys = true }
    companion object {
        private val requestMutex = Mutex()
        private val providerTimestamps = mutableMapOf<String, MutableList<Long>>()
        private val providerCooldownUntil = mutableMapOf<String, Long>()
        private val tokenUsageHistory = mutableListOf<Pair<Long, Int>>()
        private const val MAX_TOKENS_PER_MINUTE = 800_000
        private const val ONE_MINUTE_MS = 60_000L

        private fun limitsFor(providerKey: String): Pair<Int, Long> {
            val key = providerKey.lowercase()
            return when {
                key.contains("ollama") || key.contains("lm_studio") || key.contains("lm studio") -> 120 to 0L
                key.contains("groq") || key.contains("cerebras") || key.contains("openai") ||
                    key.contains("anthropic") || key.contains("claude") || key.contains("deepseek") -> 30 to 500L
                else -> 12 to 2500L
            }
        }

        suspend fun enforceRateLimit(estimatedTokens: Int = 1000, providerKey: String = "default") {
            val pKey = providerKey.lowercase()
            val (maxRpm, minGapMs) = limitsFor(pKey)
            var delayMs = 0L

            requestMutex.withLock {
                val now = System.currentTimeMillis()
                val timestamps = providerTimestamps.getOrPut(pKey) { mutableListOf() }
                timestamps.removeAll { now - it > ONE_MINUTE_MS }
                tokenUsageHistory.removeAll { now - it.first > ONE_MINUTE_MS }

                val cooldownWait = ((providerCooldownUntil[pKey] ?: 0L) - now).coerceAtLeast(0L)
                val currentTokens = tokenUsageHistory.sumOf { it.second }
                val tokensToWait = if (currentTokens + estimatedTokens > MAX_TOKENS_PER_MINUTE) {
                    tokenUsageHistory.firstOrNull()?.let { ONE_MINUTE_MS - (now - it.first) + 100 } ?: 0L
                } else 0L

                val requestsToWait = if (timestamps.size >= maxRpm) {
                    timestamps.firstOrNull()?.let { ONE_MINUTE_MS - (now - it) + 100 } ?: 0L
                } else 0L

                val timeSinceLast = now - (timestamps.lastOrNull() ?: 0L)
                val bufferWait = if (minGapMs > 0L && timestamps.isNotEmpty() && timeSinceLast < minGapMs) {
                    minGapMs - timeSinceLast
                } else 0L

                delayMs = maxOf(cooldownWait, tokensToWait, requestsToWait, bufferWait)

                if (delayMs <= 0L) {
                    val finalNow = System.currentTimeMillis()
                    timestamps.add(finalNow)
                    tokenUsageHistory.add(Pair(finalNow, estimatedTokens))
                }
            }

            if (delayMs > 0L) {
                kotlinx.coroutines.delay(delayMs)
                enforceRateLimit(estimatedTokens, providerKey)
            }
        }
    }

    private val ktorClient = HttpClient(Android) {
        expectSuccess = true
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; isLenient = true }) }
        install(HttpTimeout) { requestTimeoutMillis = 90_000; connectTimeoutMillis = 15_000; socketTimeoutMillis = 90_000 }
        install(HttpRequestRetry) {
            maxRetries = 2
            retryIf { request, response ->
                if (response.status.value == 429) {
                    com.example.domain.services.ai.AiUsageTracker.trackRateLimitError()
                    providerCooldownUntil[provider.lowercase()] = System.currentTimeMillis() + 15_000L
                }
                response.status.value == 429 || response.status.value >= 500
            }
            retryOnException(maxRetries = 2, retryOnTimeout = false)
            delayMillis { retry ->
                // Calculate exponential backoff with jitter (10s, 20s, 40s, 80s...)
                val baseDelay = (2000L * Math.pow(2.0, (retry - 1).toDouble())).toLong()
                val jitter = (Math.random() * 2000).toLong() // 0-2s jitter
                
                // If the server provides a Retry-After header, respect it
                var retryAfterMs = 0L
                try {
                    val retryAfterStr = response?.headers?.get(io.ktor.http.HttpHeaders.RetryAfter)
                    if (retryAfterStr != null) {
                        retryAfterMs = retryAfterStr.toLongOrNull()?.times(1000L) ?: 0L
                    }
                } catch(e: Exception) {}
                
                if (retryAfterMs > 0) retryAfterMs + jitter else baseDelay + jitter
            }
        }
    }

    private val isGemini = provider.lowercase().contains("gemini") || provider.lowercase().contains("google")


    private val blueprintSchema = kotlinx.serialization.json.buildJsonObject {
        put("type", kotlinx.serialization.json.JsonPrimitive("OBJECT"))
        put("properties", kotlinx.serialization.json.buildJsonObject {
            put("courseName", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("STRING")) })
            put("chapterName", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("STRING")) })
            put("topics", kotlinx.serialization.json.buildJsonObject {
                put("type", kotlinx.serialization.json.JsonPrimitive("ARRAY"))
                put("items", kotlinx.serialization.json.buildJsonObject {
                    put("type", kotlinx.serialization.json.JsonPrimitive("OBJECT"))
                    put("properties", kotlinx.serialization.json.buildJsonObject {
                        put("title", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("STRING")) })
                        put("durationMinutes", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("INTEGER")) })
                    })
                })
            })
            put("formulaCount", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("INTEGER")) })
            put("definitionCount", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("INTEGER")) })
            put("exampleCount", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("INTEGER")) })
            put("diagramCount", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("INTEGER")) })
            put("examTipCount", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("INTEGER")) })
        })
        put("required", kotlinx.serialization.json.buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive("courseName"))
            add(kotlinx.serialization.json.JsonPrimitive("chapterName"))
            add(kotlinx.serialization.json.JsonPrimitive("topics"))
            add(kotlinx.serialization.json.JsonPrimitive("formulaCount"))
            add(kotlinx.serialization.json.JsonPrimitive("definitionCount"))
            add(kotlinx.serialization.json.JsonPrimitive("exampleCount"))
            add(kotlinx.serialization.json.JsonPrimitive("diagramCount"))
            add(kotlinx.serialization.json.JsonPrimitive("examTipCount"))
        })
    }

    private val documentSchema = kotlinx.serialization.json.buildJsonObject {
        put("type", kotlinx.serialization.json.JsonPrimitive("OBJECT"))
        put("properties", kotlinx.serialization.json.buildJsonObject {
            put("schemaVersion", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("INTEGER")) })
            put("title", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("STRING")) })
            put("author", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("STRING")) })
            put("language", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("STRING")) })
            put("blocks", kotlinx.serialization.json.buildJsonObject {
                put("type", kotlinx.serialization.json.JsonPrimitive("ARRAY"))
                put("items", kotlinx.serialization.json.buildJsonObject {
                    put("type", kotlinx.serialization.json.JsonPrimitive("OBJECT"))
                    put("properties", kotlinx.serialization.json.buildJsonObject {
                        put("type", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("STRING")) })
                        put("level", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("INTEGER")) })
                        put("text", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("STRING")) })
                        put("latex", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("STRING")) })
                        put("display", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("BOOLEAN")) })
                        put("items", kotlinx.serialization.json.buildJsonObject {
                            put("type", kotlinx.serialization.json.JsonPrimitive("ARRAY"))
                            put("items", kotlinx.serialization.json.buildJsonObject {
                                put("type", kotlinx.serialization.json.JsonPrimitive("STRING"))
                            })
                        })
                        put("path", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("STRING")) })
                        put("columns", kotlinx.serialization.json.buildJsonObject {
                            put("type", kotlinx.serialization.json.JsonPrimitive("ARRAY"))
                            put("items", kotlinx.serialization.json.buildJsonObject {
                                put("type", kotlinx.serialization.json.JsonPrimitive("STRING"))
                            })
                        })
                        put("rows", kotlinx.serialization.json.buildJsonObject {
                            put("type", kotlinx.serialization.json.JsonPrimitive("ARRAY"))
                            put("items", kotlinx.serialization.json.buildJsonObject {
                                put("type", kotlinx.serialization.json.JsonPrimitive("ARRAY"))
                                put("items", kotlinx.serialization.json.buildJsonObject {
                                    put("type", kotlinx.serialization.json.JsonPrimitive("STRING"))
                                })
                            })
                        })
                        put("content", kotlinx.serialization.json.buildJsonObject {
                            put("type", kotlinx.serialization.json.JsonPrimitive("ARRAY"))
                            put("items", kotlinx.serialization.json.buildJsonObject {
                                put("type", kotlinx.serialization.json.JsonPrimitive("OBJECT"))
                                put("properties", kotlinx.serialization.json.buildJsonObject {
                                    put("type", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("STRING")) })
                                    put("value", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("STRING")) })
                                    put("latex", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("STRING")) })
                                })
                            })
                        })
                    })
                    put("required", kotlinx.serialization.json.buildJsonArray {
                        add(kotlinx.serialization.json.JsonPrimitive("type"))
                    })
                })
            })
        })
        put("required", kotlinx.serialization.json.buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive("schemaVersion"))
            add(kotlinx.serialization.json.JsonPrimitive("title"))
            add(kotlinx.serialization.json.JsonPrimitive("blocks"))
        })
    }

    
    suspend fun debugLatex(latexCode: String, logContent: String, customSystemPrompt: String? = null): String {
        val effectiveLog = logContent.ifBlank { "No log provided. Perform syntax check and fix unclosed environments, broken syntax, or missing packages." }
        val debugSystemPrompt = customSystemPrompt?.ifBlank { null }
            ?: com.example.domain.models.DefaultPrompts.DEFAULT_LATEX_DEBUGGER_PROMPT

        val userPrompt = """LaTeX Code:
$latexCode

Compiler Log:
$effectiveLog""".trimIndent()

        val rawResponse = generateContent(
            prompt = userPrompt, 
            customSystemPrompt = debugSystemPrompt, 
            mimeType = "text/plain",
            maxTokens = 8192
        )

        val codeBlockRegex = Regex("```(?:python)?(.*?)```", RegexOption.DOT_MATCHES_ALL)
        val matchResult = codeBlockRegex.find(rawResponse)
        return if (matchResult != null) {
            matchResult.groupValues[1].trim()
        } else {
            rawResponse.replace(Regex("^```(?:python)?", RegexOption.IGNORE_CASE), "")
                .replace(Regex("```$", RegexOption.IGNORE_CASE), "")
                .trim()
        }
    }

    suspend fun generateBlueprint(extractedText: String, customSystemPrompt: String? = null): String {
        val cleanKey = apiKey.replace(" ", "").trim()
        requireKey(cleanKey)
        val blueprintSystemPrompt = customSystemPrompt?.ifBlank { null }
            ?: com.example.domain.models.DefaultPrompts.DEFAULT_BLUEPRINT_PROMPT
        return if (isGemini) {
            generateWithGemini(extractedText, cleanKey, blueprintSystemPrompt)
        } else {
            generateWithOpenAiCompatible(extractedText, cleanKey, blueprintSystemPrompt)
        }
    }

    suspend fun generateContent(prompt: String, customSystemPrompt: String? = null, mimeType: String? = null, useDocumentSchema: Boolean = false, maxTokens: Int? = null): String {
        val cleanKey = apiKey.replace(" ", "").trim()
        requireKey(cleanKey)
        val resolved = com.example.domain.models.AiProvider.fromString(provider)
        if (isGemini) {
            val schema = null // if (useDocumentSchema) documentSchema else null
            return sendGeminiRequest(cleanKey, prompt, customSystemPrompt, mimeType, schema, maxTokens)
        } else if (resolved == com.example.domain.models.AiProvider.ANTHROPIC_CLAUDE) {
            return sendAnthropicRequest(cleanKey, prompt, customSystemPrompt, maxTokens)
        } else {
            val messages = mutableListOf<OpenAiMessage>()
            if (customSystemPrompt != null) messages.add(OpenAiMessage("system", customSystemPrompt))
            messages.add(OpenAiMessage("user", prompt))
            return sendKtorRequest(
                baseUrl = getOpenAiBaseUrl(),
                cleanKey = cleanKey,
                reqModel = model.ifBlank { "gpt-4o-mini" },
                messages = messages,
                temp = temperature,
                maxTokens = maxTokens,
                isJson = (mimeType == "application/json")
            )
        }
    }

    suspend fun testConnection(): Boolean {
        val cleanKey = apiKey.replace(" ", "").trim()
        requireKey(cleanKey)
        val resolved = com.example.domain.models.AiProvider.fromString(provider)
        if (isGemini) {
            sendGeminiRequest(cleanKey, "Reply with 'Test'")
            return true
        } else if (resolved == com.example.domain.models.AiProvider.ANTHROPIC_CLAUDE) {
            sendAnthropicRequest(cleanKey, "Reply with 'Test'", null, 16)
            return true
        } else {
            sendKtorRequest(getOpenAiBaseUrl(), cleanKey, model.ifBlank { "gpt-4o-mini" }, listOf(OpenAiMessage("user", "Reply with 'Test'")), 0f, 5, isJson = false)
            return true
        }
    }

    private fun requireKey(cleanKey: String) {
        val isLocal = com.example.domain.models.AiProvider.fromString(provider).isLocal
        if ((cleanKey.isEmpty() || cleanKey == "placeholder") && !isLocal) {
            throw IllegalArgumentException("A valid API Key is required. Please configure your API key in AI Settings.")
        }
    }

    private suspend fun generateWithGemini(extractedText: String, cleanKey: String, sysPrompt: String): String {
        return sendGeminiRequest(cleanKey, extractedText, sysPrompt, "application/json", null)
    }

    private suspend fun generateWithOpenAiCompatible(extractedText: String, cleanKey: String, sysPrompt: String): String {
        val messages = listOf(OpenAiMessage("system", sysPrompt), OpenAiMessage("user", extractedText))
        return sendKtorRequest(getOpenAiBaseUrl(), cleanKey, model, messages, temperature, isJson = true)
    }

    private suspend fun sendGeminiRequest(cleanKey: String, prompt: String, sysPrompt: String? = null, mimeType: String? = null, schema: JsonObject? = null, maxTokens: Int? = null): String {
        val estimatedTokens = (prompt.length + (sysPrompt?.length ?: 0)) / 4
        enforceRateLimit(estimatedTokens, provider)
        com.example.domain.services.ai.AiUsageTracker.trackRequest(featureName, estimatedTokens)

        val rawCandidateModels = listOf(
            model.ifBlank { "gemini-1.5-flash" },
            "gemini-2.0-flash",
            "gemini-1.5-flash",
            "gemini-1.5-pro",
            "gemini-1.5-flash-8b"
        ).distinct()
        val candidateModels = rawCandidateModels.map {
            if (it.contains("2.5")) "gemini-1.5-flash" else it
        }.distinct()

        var lastException: Exception? = null

        for (targetModel in candidateModels) {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/${targetModel}:generateContent?key=$cleanKey"
            val requestPayload = GeminiRequest(
                contents = listOf(GeminiContent(parts = listOf(GeminiPart(prompt)))),
                systemInstruction = sysPrompt?.let { GeminiSystemInstruction(listOf(GeminiPart(it))) },
                generationConfig = GeminiGenConfig(temperature, mimeType, schema, maxTokens)
            )

            for (attempt in 1..3) {
                try {
                    com.example.utils.AppLogger.d("AiNetwork", "Sending Gemini request to $targetModel (${prompt.length} chars) - attempt $attempt/3")
                    val response: HttpResponse = ktorClient.post(url) {
                        contentType(ContentType.Application.Json)
                        setBody(requestPayload)
                    }
                    val jsonResponse = jsonFormat.decodeFromString<GeminiResponse>(response.bodyAsText())
                    com.example.utils.AppLogger.d("AiNetwork", "Gemini request successful")
                    val rawText = jsonResponse.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text
                        ?: throw IllegalStateException("Empty response from Gemini")
                    return if (mimeType == "application/json") extractJson(rawText) else rawText.trim()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: ClientRequestException) {
                    val statusCode = e.response.status.value
                    val errorBody = try { e.response.bodyAsText().take(120) } catch (_: Exception) { "" }
                    val err = "API Error $statusCode: $errorBody"
                    com.example.utils.AppLogger.e("AiNetwork", err, e)
                    lastException = Exception(err)

                    if (statusCode == 429 || statusCode == 408) {
                        com.example.domain.services.ai.AiUsageTracker.trackRateLimitError()
                    providerCooldownUntil[provider.lowercase()] = System.currentTimeMillis() + 15_000L
                        if (attempt < 3) {
                            kotlinx.coroutines.delay(2000L * attempt * attempt)
                            continue
                        }
                    }
                    if (statusCode == 404 || statusCode == 400) {
                        // Current model might not exist, be deprecated, or require different params; try next candidate model
                        break
                    }
                    throw Exception(err)
                } catch (e: Exception) {
                    lastException = e
                    com.example.utils.AppLogger.w("AiNetwork", "Gemini $targetModel attempt $attempt failed with network error: ${e.message}")
                    if (attempt < 3) {
                        kotlinx.coroutines.delay(1500L * attempt)
                    }
                }
            }
        }

        val err = lastException?.message ?: "Network Error: Unknown failure connecting to Gemini"
        com.example.utils.AppLogger.e("AiNetwork", err, lastException)
        throw Exception(err)
    }

    private suspend fun sendKtorRequest(baseUrl: String, cleanKey: String, reqModel: String, messages: List<OpenAiMessage>, temp: Float, maxTokens: Int? = null, isJson: Boolean = false): String {
        val estimatedTokens = messages.sumOf { (it.content ?: "").length } / 4
        enforceRateLimit(estimatedTokens, provider)
        com.example.domain.services.ai.AiUsageTracker.trackRequest(featureName, estimatedTokens)
        val requestPayload = OpenAiRequest(reqModel, messages, temp, maxTokens)
        
        var lastException: Exception? = null
        for (attempt in 1..3) {
            try {
                com.example.utils.AppLogger.d("AiNetwork", "Sending OpenAI request to $reqModel (${messages.size} messages) - attempt $attempt/3")
                val response: HttpResponse = ktorClient.post(baseUrl) {
                    contentType(ContentType.Application.Json)
                    val resolved = com.example.domain.models.AiProvider.fromString(provider)
                    if (cleanKey.isNotEmpty() && resolved != com.example.domain.models.AiProvider.OLLAMA) header(HttpHeaders.Authorization, "Bearer $cleanKey")
                    if (resolved == com.example.domain.models.AiProvider.OPENROUTER) {
                        header("HTTP-Referer", "https://github.com/limon115/Aipdfmaker")
                        header("X-Title", "DocMorph")
                    }
                    setBody(requestPayload)
                }
                val jsonResponse = jsonFormat.decodeFromString<OpenAiResponse>(response.bodyAsText())
                com.example.utils.AppLogger.d("AiNetwork", "OpenAI request successful")
                val rawText = jsonResponse.choices.firstOrNull()?.message?.content ?: throw IllegalStateException("Empty response from Provider")
                return if (isJson) extractJson(rawText) else rawText.trim()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: ClientRequestException) {
                val statusCode = e.response.status.value
                val errorBody = try { e.response.bodyAsText().take(120) } catch (_: Exception) { "" }
                val err = "API Error $statusCode: $errorBody"
                com.example.utils.AppLogger.e("AiNetwork", err, e)
                lastException = Exception(err)

                if (statusCode == 429 || statusCode == 408) {
                    if (attempt < 3) {
                        kotlinx.coroutines.delay(2000L * attempt * attempt)
                        continue
                    }
                }
                throw Exception(err)
            } catch (e: Exception) {
                lastException = e
                com.example.utils.AppLogger.w("AiNetwork", "OpenAI attempt $attempt failed with network error: ${e.message}")
                if (attempt < 3) {
                    kotlinx.coroutines.delay(1500L * attempt)
                }
            }
        }
        val err = "Network Error: ${lastException?.message}"
        com.example.utils.AppLogger.e("AiNetwork", err, lastException)
        throw Exception(err)
    }

    
    private fun extractJson(rawText: String): String {
        val startIndex = rawText.indexOfFirst { it == '{' || it == '[' }
        val endIndex = rawText.indexOfLast { it == '}' || it == ']' }
        if (startIndex != -1 && endIndex != -1 && startIndex <= endIndex) {
            return rawText.substring(startIndex..endIndex)
        }
        return rawText.trim()
    }

    private fun getOpenAiBaseUrl(): String = com.example.domain.models.AiProvider.fromString(provider).chatCompletionsUrl

    private suspend fun sendAnthropicRequest(
        cleanKey: String,
        prompt: String,
        sysPrompt: String?,
        maxTokens: Int?
    ): String = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val targetModel = model.ifBlank { com.example.domain.models.AiProvider.ANTHROPIC_CLAUDE.defaultModel }
        val payload = org.json.JSONObject().apply {
            put("model", targetModel)
            put("max_tokens", maxTokens ?: 4096)
            put("temperature", temperature.toDouble())
            if (!sysPrompt.isNullOrBlank()) put("system", sysPrompt)
            put("messages", org.json.JSONArray().put(
                org.json.JSONObject().put("role", "user").put("content", prompt)
            ))
        }
        val req = okhttp3.Request.Builder()
            .url(com.example.domain.models.AiProvider.ANTHROPIC_CLAUDE.chatCompletionsUrl)
            .header("x-api-key", cleanKey)
            .header("anthropic-version", "2023-06-01")
            .header("content-type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
        okhttp3.OkHttpClient.Builder()
            .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(120, java.util.concurrent.TimeUnit.SECONDS)
            .build()
            .newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) throw Exception("Anthropic API Error ${res.code}: $body")
                val content = org.json.JSONObject(body).optJSONArray("content")
                content?.optJSONObject(0)?.optString("text") ?: ""
            }
    }
}