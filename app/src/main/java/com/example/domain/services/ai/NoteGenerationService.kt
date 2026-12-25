package com.example.domain.services.ai

import com.example.data.network.AiNetworkClient
import com.example.data.cache.AiResponseCache
import com.example.domain.models.DefaultPrompts

class NoteGenerationService(
    private val aiClient: AiNetworkClient,
    private val cache: AiResponseCache,
    private val customPromptTemplate: String? = null,
    private val customHscPromptTemplate: String? = null
) {
    suspend fun generateDocumentForTopic(
        topicTitle: String,
        blueprintContext: String,
        relevantContext: String,
        noteStyle: String = "University Level",
        ai2Provider: String,
        ai2Model: String,
        ai2ApiKey: String,
        ai2Temperature: Float,
        alreadyCoveredSummary: String = ""
    ): String {
        val clientForGeneration = AiNetworkClient(
            provider = ai2Provider,
            apiKey = ai2ApiKey,
            model = ai2Model,
            temperature = ai2Temperature
        )

        val isHscLevel = noteStyle.contains("HSC", ignoreCase = true)
        val hasCustomUniOverride = !customPromptTemplate.isNullOrBlank() &&
            customPromptTemplate.trim() != DefaultPrompts.DEFAULT_NOTE_GENERATION_PROMPT.trim()

        val systemPrompt = when {
            isHscLevel -> getHscPrompt(topicTitle)
            hasCustomUniOverride -> applyTopic(customPromptTemplate!!, topicTitle, "Topic: $topicTitle")
            else -> getUniversityPrompt(topicTitle)
        }

        val continuityBlock = if (alreadyCoveredSummary.isNotBlank()) {
            """
            ALREADY COVERED IN EARLIER TOPICS (CRITICAL — DO NOT re-define, re-derive, re-draw TikZ diagrams, or repeat worked examples already listed below; reuse the EXACT same variable symbols established earlier):
            $alreadyCoveredSummary

            """.trimIndent()
        } else ""

        val prompt = """
            $continuityBlock
            CURRENT TOPIC TO WRITE: $topicTitle

            BLUEPRINT ROADMAP & CONTENT INSTRUCTIONS (follow overallRoadmap, contentGuidelines, and this topic's writerInstructions strictly while obeying all LaTeX rules in the system prompt):
            $blueprintContext

            RELEVANT SOURCE TEXT FOR THIS TOPIC:
            $relevantContext
        """.trimIndent()

        val cachedResponse = cache.get(prompt, systemPrompt, ai2Model)
        if (cachedResponse != null) {
            com.example.domain.services.ai.AiUsageTracker.trackCacheHit()
            return cleanLatex(cachedResponse)
        }

        val rawResponse = try {
            clientForGeneration.generateContent(prompt, systemPrompt, "text/plain", true)
        } catch (e: Exception) {
            e.printStackTrace()
            com.example.utils.AppLogger.e("NoteGenerationService", "Using mock note due to error", e)
            """
            \section{Mock Notes for $topicTitle}
            This is a mock note generated because the AI API call failed or the API key was invalid.
            """.trimIndent()
        }

        cache.put(prompt, systemPrompt, ai2Model, rawResponse)

        return cleanLatex(rawResponse)
    }

    private fun getHscPrompt(topicTitle: String): String {
        val template = customHscPromptTemplate?.ifBlank { null }
            ?: DefaultPrompts.DEFAULT_NOTE_GENERATION_HSC_PROMPT
        return applyTopic(template, topicTitle, "Write HSC notes for: $topicTitle")
    }

    private fun getUniversityPrompt(topicTitle: String): String {
        val template = customPromptTemplate?.ifBlank { null }
            ?: DefaultPrompts.DEFAULT_NOTE_GENERATION_PROMPT
        return applyTopic(template, topicTitle, "Write notes for: $topicTitle")
    }

    private fun applyTopic(template: String, topicTitle: String, fallbackSuffix: String): String {
        return if (template.contains("${'$'}topicTitle")) {
            template.replace("${'$'}topicTitle", topicTitle)
        } else {
            "$template\n\n$fallbackSuffix"
        }
    }

    private fun cleanLatex(raw: String): String = com.example.domain.services.pdf.LatexDocumentBuilder.sanitizeFragment(raw)
}
