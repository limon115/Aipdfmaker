package com.example.domain.services.ai

import com.example.domain.models.AiProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class DiscoveredModel(val id: String, val displayName: String, val badge: String? = null)

object ModelDiscoveryService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun fetchModels(provider: AiProvider, rawApiKey: String): Result<List<DiscoveredModel>> =
        withContext(Dispatchers.IO) {
            val apiKey = rawApiKey.replace(" ", "").trim()
            if (apiKey.isEmpty() && !provider.isLocal) {
                return@withContext Result.failure(IllegalArgumentException("Enter an API key first."))
            }
            try {
                when (provider) {
                    AiProvider.GOOGLE_GEMINI -> fetchGeminiModels(apiKey)
                    AiProvider.ANTHROPIC_CLAUDE -> fetchAnthropicModels(apiKey)
                    else -> fetchGenericModels(provider, apiKey)
                }
            } catch (e: Exception) { Result.failure(e) }
        }

    private fun fetchGeminiModels(apiKey: String): Result<List<DiscoveredModel>> {
        val req = Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/models?key=$apiKey").get().build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return Result.failure(Exception("Invalid key or API error (${res.code})"))
            val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("models") ?: return Result.success(emptyList())
            val out = mutableListOf<DiscoveredModel>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val methods = obj.optJSONArray("supportedGenerationMethods")
                var canGen = false
                if (methods != null) for (j in 0 until methods.length()) if (methods.optString(j) == "generateContent") canGen = true
                if (!canGen) continue
                val id = obj.optString("name", "").removePrefix("models/").ifBlank { continue }
                out.add(DiscoveredModel(id, obj.optString("displayName", id).ifBlank { id }, badgeFor(id)))
            }
            return Result.success(out.sortedBy { sortRank(it.id) })
        }
    }

    private fun fetchAnthropicModels(apiKey: String): Result<List<DiscoveredModel>> {
        val req = Request.Builder().url(AiProvider.ANTHROPIC_CLAUDE.modelsUrl)
            .header("x-api-key", apiKey).header("anthropic-version", "2023-06-01").get().build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return Result.failure(Exception("Invalid key or API error (${res.code})"))
            val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("data") ?: return Result.success(emptyList())
            val out = (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = obj.optString("id", "").ifBlank { return@mapNotNull null }
                DiscoveredModel(id, obj.optString("display_name", id).ifBlank { id }, badgeFor(id))
            }
            return Result.success(out.sortedBy { sortRank(it.id) })
        }
    }

    private fun fetchGenericModels(provider: AiProvider, apiKey: String): Result<List<DiscoveredModel>> {
        val req = Request.Builder().url(provider.modelsUrl).get().apply {
            if (apiKey.isNotEmpty()) header("Authorization", "Bearer $apiKey")
            if (provider == AiProvider.OPENROUTER) {
                header("HTTP-Referer", "https://github.com/limon115/Aipdfmaker")
                header("X-Title", "DocMorph")
            }
        }.build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return Result.failure(Exception("Invalid key or API error (${res.code})"))
            val raw = res.body?.string().orEmpty().trim()
            val arr = when {
                raw.startsWith("[") -> JSONArray(raw)
                else -> {
                    val obj = JSONObject(raw)
                    obj.optJSONArray("data") ?: obj.optJSONArray("models") ?: return Result.success(emptyList())
                }
            }
            val out = (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = (obj.optString("id").ifBlank { obj.optString("name") }).ifBlank { return@mapNotNull null }
                DiscoveredModel(id, id, badgeFor(id))
            }
            return Result.success(out.sortedBy { sortRank(it.id) })
        }
    }

    private fun badgeFor(id: String): String? {
        val l = id.lowercase()
        return when {
            l.endsWith(":free") -> "Free"
            l.contains("2.5-flash") || l.contains("gpt-4o-mini") || l.contains("llama-3.3-70b") -> "Recommended"
            l.contains("pro") || l.contains("opus") || l.contains("r1") || l.startsWith("o1") || l.startsWith("o3") -> "Reasoning"
            l.contains("flash") || l.contains("mini") || l.contains("haiku") -> "Fast"
            else -> null
        }
    }

    private fun sortRank(id: String): Int = when (badgeFor(id)) {
        "Free" -> 0; "Recommended" -> 1; "Reasoning" -> 2; "Fast" -> 3; else -> 4
    }
}
