package com.example.domain.services.ai

import com.example.domain.models.AiProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class DiscoveredModel(
    val id: String,
    val displayName: String,
    val badge: String? = null
)

object ModelDiscoveryService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun fetchModels(provider: AiProvider, rawApiKey: String): Result<List<DiscoveredModel>> =
        withContext(Dispatchers.IO) {
            val apiKey = rawApiKey.replace(" ", "").trim()
            val isLocal = provider == AiProvider.OLLAMA || provider == AiProvider.LM_STUDIO
            if (apiKey.isEmpty() && !isLocal) {
                return@withContext Result.failure(IllegalArgumentException("Enter an API key first."))
            }

            try {
                when (provider) {
                    AiProvider.GOOGLE_GEMINI -> fetchGeminiModels(apiKey)
                    AiProvider.ANTHROPIC_CLAUDE -> fetchAnthropicModels(apiKey)
                    AiProvider.OPENAI -> fetchOpenAiModels("https://api.openai.com/v1/models", apiKey)
                    AiProvider.OPENROUTER -> fetchOpenAiModels("https://openrouter.ai/api/v1/models", apiKey)
                    AiProvider.OLLAMA -> fetchOpenAiModels("http://10.0.2.2:11434/v1/models", apiKey)
                    AiProvider.LM_STUDIO -> fetchOpenAiModels("http://10.0.2.2:1234/v1/models", apiKey)
                    AiProvider.CUSTOM -> fetchOpenAiModels("https://api.openai.com/v1/models", apiKey)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun fetchGeminiModels(apiKey: String): Result<List<DiscoveredModel>> {
        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models?key=$apiKey")
            .get()
            .build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return Result.failure(Exception("Invalid key or API error (${res.code})"))
            val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("models")
                ?: return Result.success(emptyList())
            val out = mutableListOf<DiscoveredModel>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val methods = obj.optJSONArray("supportedGenerationMethods")
                var canGen = false
                if (methods != null) {
                    for (j in 0 until methods.length()) {
                        if (methods.optString(j) == "generateContent") { canGen = true; break }
                    }
                }
                if (!canGen) continue
                val id = obj.optString("name", "").removePrefix("models/")
                if (id.isBlank()) continue
                val label = obj.optString("displayName", id).ifBlank { id }
                out.add(DiscoveredModel(id, label, badgeFor(id)))
            }
            return Result.success(out.sortedBy { sortRank(it.id) })
        }
    }

    private fun fetchAnthropicModels(apiKey: String): Result<List<DiscoveredModel>> {
        val req = Request.Builder()
            .url("https://api.anthropic.com/v1/models")
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .get()
            .build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return Result.failure(Exception("Invalid key or API error (${res.code})"))
            val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("data")
                ?: return Result.success(emptyList())
            val out = (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = obj.optString("id", "").ifBlank { return@mapNotNull null }
                DiscoveredModel(id, obj.optString("display_name", id).ifBlank { id }, badgeFor(id))
            }
            return Result.success(out.sortedBy { sortRank(it.id) })
        }
    }

    private fun fetchOpenAiModels(url: String, apiKey: String): Result<List<DiscoveredModel>> {
        val req = Request.Builder().url(url).get().apply {
            if (apiKey.isNotEmpty()) header("Authorization", "Bearer $apiKey")
        }.build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return Result.failure(Exception("Invalid key or API error (${res.code})"))
            val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("data")
                ?: return Result.success(emptyList())
            val out = (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = obj.optString("id", "").ifBlank { return@mapNotNull null }
                DiscoveredModel(id, id, badgeFor(id))
            }
            return Result.success(out.sortedBy { sortRank(it.id) })
        }
    }

    private fun badgeFor(id: String): String? {
        val l = id.lowercase()
        return when {
            l.contains("2.5-flash") || l.contains("gpt-4o-mini") -> "Recommended"
            l.contains("pro") || l.contains("opus") || l.contains("reason") || l.startsWith("o1") || l.startsWith("o3") -> "Reasoning"
            l.contains("flash") || l.contains("mini") || l.contains("haiku") -> "Fast"
            else -> null
        }
    }

    private fun sortRank(id: String): Int = when (badgeFor(id)) {
        "Recommended" -> 0
        "Reasoning" -> 1
        "Fast" -> 2
        else -> 3
    }
}
