package com.example.domain.services.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.Data
import com.example.data.database.AppDatabase
import com.example.data.datastore.AiSettingsDataStore
import com.example.data.network.AiNetworkClient
import com.example.domain.services.ai.BlueprintService
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import timber.log.Timber

class BlueprintWorker(
    private val context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        const val KEY_STEP = "step"
        const val KEY_PERCENT = "percent"
        const val KEY_MESSAGE = "message"
    }

    private suspend fun reportProgress(step: Int, percent: Int, message: String) {
        setProgress(
            androidx.work.workDataOf(
                KEY_STEP to step,
                KEY_PERCENT to percent,
                KEY_MESSAGE to message
            )
        )
    }

    override suspend fun doWork(): Result {
        val projectId = inputData.getInt("project_id", -1)
        if (projectId == -1) {
            val errorMsg = "Invalid project ID"
            Timber.e("BlueprintWorker: $errorMsg")
            com.example.utils.AppLogger.e("BlueprintWorker", errorMsg)
            return Result.failure(androidx.work.workDataOf("error" to errorMsg))
        }

        try {
            // Fast path: reuse persistent cached blueprint if already generated
            val cacheDirPersistent = java.io.File(context.filesDir, "blueprints").apply { mkdirs() }
            val persistentFile = java.io.File(cacheDirPersistent, "blueprint_${projectId}.json")
            if (persistentFile.exists() && persistentFile.length() > 20L) {
                com.example.utils.AppLogger.i("BlueprintWorker", "Reusing cached blueprint for project $projectId")
                val outputData = Data.Builder()
                    .putString("blueprint_file", persistentFile.name)
                    .build()
                return Result.success(outputData)
            }

            reportProgress(0, 15, "Loading project source text...")
            // Fetch project from DB
            val projectDao = AppDatabase.getDatabase(context).projectDao()
            val project = projectDao.getProjectById(projectId)
            val extractedText = project?.sourceText ?: ""

            if (extractedText.isBlank()) {
                val errorMsg = "No source text found for this project. Please import or enter notes first."
                Timber.e("BlueprintWorker: $errorMsg")
                com.example.utils.AppLogger.e("BlueprintWorker", errorMsg)
                return Result.failure(androidx.work.workDataOf("error" to errorMsg))
            }

            reportProgress(0, 30, "Loaded ${extractedText.length} characters")
            // Init AI client via robust candidate resolution
            val dataStore = AiSettingsDataStore(context)
            val settings = dataStore.aiSettingsFlow.first()
            val candidates = settings.resolveCandidates(primarySlot = 1)

            var summary: com.example.domain.models.BlueprintSummary? = null

            if (candidates.isEmpty()) {
                reportProgress(1, 55, "No API key set — building offline blueprint...")
                com.example.utils.AppLogger.w("BlueprintWorker", "No AI API key configured for Blueprint Builder. Generating smart offline structured blueprint.")
                summary = BlueprintService.generateFallbackBlueprint(extractedText)
            } else {
                var lastError: Exception? = null

                for (candidate in candidates) {
                    try {
                        val pct = 45 + (candidates.indexOf(candidate) * 10).coerceAtMost(30)
                        reportProgress(1, pct, "Calling ${candidate.provider} (${candidate.model})...")
                        com.example.utils.AppLogger.i("BlueprintWorker", "Attempting blueprint generation via ${candidate.provider} (${candidate.model})")
                        val aiClient = AiNetworkClient(
                            provider = candidate.provider,
                            apiKey = candidate.apiKey,
                            model = candidate.model,
                            temperature = candidate.temperature,
                            featureName = "Knowledge Blueprint"
                        )
                        val blueprintService = BlueprintService(aiClient)
                        val result = blueprintService.generateBlueprint(extractedText, settings.promptBlueprint)

                        if (result.isSuccess && result.getOrNull() != null) {
                            summary = result.getOrNull()
                            com.example.utils.AppLogger.i("BlueprintWorker", "Successfully generated blueprint via ${candidate.provider}")
                            break
                        } else {
                            lastError = result.exceptionOrNull() as? Exception ?: Exception("Generation failed")
                            com.example.utils.AppLogger.w("BlueprintWorker", "Candidate ${candidate.provider} failed: ${lastError.message}")
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        lastError = e
                        com.example.utils.AppLogger.w("BlueprintWorker", "Exception in candidate ${candidate.provider}: ${e.message}, trying next candidate")
                    }
                }

                // If all AI candidates fail (e.g. invalid key, quota limit, network unreachable), gracefully fallback!
                if (summary == null) {
                    reportProgress(1, 80, "All providers failed — using offline fallback...")
                    com.example.utils.AppLogger.w("BlueprintWorker", "All AI candidates failed (${lastError?.message}). Using smart offline structured blueprint fallback.")
                    summary = BlueprintService.generateFallbackBlueprint(extractedText)
                }
            }

            if (summary != null) {
                val jsonFormat = Json { ignoreUnknownKeys = true; encodeDefaults = true }
                val summaryJson = jsonFormat.encodeToString(summary)
                
                reportProgress(2, 92, "Saving blueprint cache...")
                // Save JSON persistently in filesDir/blueprints (survives cache cleanup & Note Gen retries)
                val tempFile = java.io.File(cacheDirPersistent, "blueprint_${projectId}.json")
                tempFile.writeText(summaryJson, Charsets.UTF_8)

                val outputData = Data.Builder()
                    .putString("blueprint_file", tempFile.name)
                    .build()
                    
                return Result.success(outputData)
            } else {
                val errorMsg = "Failed to construct blueprint from source text."
                com.example.utils.AppLogger.e("BlueprintWorker", errorMsg)
                return Result.failure(androidx.work.workDataOf("error" to errorMsg))
            }

        } catch (e: Exception) {
            val errorMsg = e.message ?: "Unknown exception during blueprint generation"
            com.example.utils.AppLogger.e("BlueprintWorker", "Exception during blueprint generation", e)
            return Result.failure(androidx.work.workDataOf("error" to errorMsg))
        }
    }
}
