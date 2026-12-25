package com.example.domain.services.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.database.AppDatabase
import com.example.data.database.DocumentSnippetEntity
import com.example.data.datastore.AiSettingsDataStore
import com.example.data.network.AiNetworkClient
import com.example.domain.models.BlueprintSummary
import com.example.domain.repository.LatexCompilerRepository
import com.example.domain.services.ai.NoteGenerationService
import com.example.domain.services.ai.TextChunker
import com.example.domain.services.ai.TopicContextRetriever
import com.example.data.cache.AiResponseCache
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import java.io.File
import android.os.Environment


class NoteGenerationWorker(
    private val context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        const val PROGRESS = "Progress"
        const val TOTAL = "Total"
        const val CURRENT_TOPIC = "CurrentTopic"
        const val ERROR = "Error"
    }

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val channelId = "NoteGenerationChannel"

    init {
        createNotificationChannel()
    }

    override suspend fun doWork(): Result {
        val projectId = inputData.getInt("PROJECT_ID", -1)
        val blueprintFilePath = inputData.getString("BLUEPRINT_FILE")
        val blueprintJson = when {
            !blueprintFilePath.isNullOrBlank() && File(blueprintFilePath).exists() ->
                File(blueprintFilePath).readText(Charsets.UTF_8)
            else -> inputData.getString("BLUEPRINT_JSON") ?: ""
        }

        if (projectId == -1 || blueprintJson.isEmpty()) {
            return Result.failure(workDataOf(ERROR to "Invalid Input Data"))
        }

        val blueprint = try {
            Json.decodeFromString<BlueprintSummary>(blueprintJson)
        } catch (e: Exception) {
            return Result.failure(workDataOf(ERROR to "Failed to parse blueprint"))
        }

        val db = AppDatabase.getDatabase(context)
        val projectDao = db.projectDao()
        val project = projectDao.getProjectById(projectId)
        val sourceText = project?.sourceText ?: ""
        val noteStyle = project?.noteStyle ?: "University Level"

        if (sourceText.isEmpty()) {
            return Result.failure(workDataOf(ERROR to "Source text is empty"))
        }

        val dataStore = AiSettingsDataStore(context)
        val settings = dataStore.aiSettingsFlow.first()
        val candidates = settings.resolveCandidates(primarySlot = 2)

        if (candidates.isEmpty()) {
            val errorMsg = "No AI API key found. Please configure your API key in AI Settings."
            com.example.utils.AppLogger.e("NoteGenWorker", errorMsg)
            project?.let { projectDao.updateProject(it.copy(status = "Failed", lastUpdated = System.currentTimeMillis())) }
            showCompletedNotification("Generation failed: No API key configured", projectId)
            return Result.failure(workDataOf(ERROR to errorMsg))
        }

        val primaryCandidate = candidates.first()
        val dummyClient = AiNetworkClient(
            provider = primaryCandidate.provider,
            apiKey = primaryCandidate.apiKey,
            model = primaryCandidate.model,
            temperature = primaryCandidate.temperature,
            featureName = "Note Generation"
        )
        val cache = AiResponseCache(context)
        val service = NoteGenerationService(dummyClient, cache, settings.promptNoteGeneration, settings.promptNoteGenerationHsc)
        val snippetDao = db.documentSnippetDao()
        val totalTopics = blueprint.topics.size

        try {
            setForeground(createForegroundInfo("Starting generation...", 0, totalTopics, projectId))
            
            val chunker = TextChunker()
            val retriever = TopicContextRetriever()
            val chunks = chunker.chunkText(sourceText, 3000, 300)
            
            val existingSnippets = snippetDao.getSnippetsForProject(projectId).first()
            val completedTopics = existingSnippets.map { it.topicTitle }.toSet()
            val sectionRegex = Regex("""\\(?:sub)?section\{([^}]+)\}""")
            val coveredSections = mutableListOf<String>()
            existingSnippets.forEach { snip ->
                val heads = sectionRegex.findAll(snip.jsonContent).map { it.groupValues[1].trim() }.toList()
                if (heads.isNotEmpty()) {
                    coveredSections.add("- ${snip.topicTitle}: ${heads.joinToString(", ")}")
                } else {
                    coveredSections.add("- ${snip.topicTitle}")
                }
            }
            
            blueprint.topics.forEachIndexed { index, topic ->
                if (completedTopics.contains(topic.title)) {
                    // Skip already generated topic (Resumability)
                    setProgress(workDataOf(PROGRESS to index, TOTAL to totalTopics, CURRENT_TOPIC to "${topic.title} (Cached)"))
                    return@forEachIndexed
                }

                setProgress(workDataOf(PROGRESS to index, TOTAL to totalTopics, CURRENT_TOPIC to topic.title))
                setForeground(createForegroundInfo("Generating: ${topic.title}", index, totalTopics, projectId))

                // Retrieve only relevant chunks for this topic
                val relevantContextForTopic = retriever.retrieveContext(topic.title, chunks, 8000)
                
                var topicHtml: String = ""
                for (candidate in candidates) {
                    val result = service.generateDocumentForTopic(
                        topicTitle = topic.title,
                        blueprintContext = blueprintJson,
                        relevantContext = relevantContextForTopic,
                        noteStyle = noteStyle,
                        ai2Provider = candidate.provider,
                        ai2Model = candidate.model,
                        ai2ApiKey = candidate.apiKey,
                        ai2Temperature = candidate.temperature,
                        alreadyCoveredSummary = coveredSections.joinToString("\n"),
                        pdfEngine = settings.pdfEngine
                    )
                    if (result.isNotBlank() && !result.contains("Mock Notes for")) {
                        topicHtml = result
                        break
                    }
                    com.example.utils.AppLogger.w("NoteGenWorker", "Candidate ${candidate.provider} produced mock/empty note, trying next candidate")
                }

                if (topicHtml.isBlank()) {
                    // Fallback to primary candidate's output
                    topicHtml = service.generateDocumentForTopic(
                        topicTitle = topic.title,
                        blueprintContext = blueprintJson,
                        relevantContext = relevantContextForTopic,
                        noteStyle = noteStyle,
                        ai2Provider = primaryCandidate.provider,
                        ai2Model = primaryCandidate.model,
                        ai2ApiKey = primaryCandidate.apiKey,
                        ai2Temperature = primaryCandidate.temperature,
                        alreadyCoveredSummary = coveredSections.joinToString("\n"),
                        pdfEngine = settings.pdfEngine
                    )
                }

                val html = topicHtml

                val snippet = DocumentSnippetEntity(
                    projectId = projectId,
                    topicTitle = topic.title,
                    jsonContent = html,
                    orderIndex = index
                )
                snippetDao.insertSnippet(snippet)
                val newHeads = sectionRegex.findAll(html).map { it.groupValues[1].trim() }.toList()
                if (newHeads.isNotEmpty()) {
                    coveredSections.add("- ${topic.title}: ${newHeads.joinToString(", ")}")
                } else {
                    coveredSections.add("- ${topic.title}")
                }
            }
            
            // Combine all snippets and write main.tex to project folder
            if (project != null) {
                try {
                    val allSnippets = snippetDao.getSnippetsForProject(projectId).first()
                    val masterLatex = allSnippets.joinToString("\n\n") { it.jsonContent }
                    
                    val safeName = com.example.utils.FileUtils.getSafeFileName(project.title, "Project")
                    val baseDir = com.example.utils.FileUtils.getExportDirectory(context, "aipdfs/$safeName")
                    
                    if (settings.pdfEngine == com.example.domain.models.PdfEngine.TYPST) {
                        val fullTypst = com.example.domain.services.pdf.TypstDocumentBuilder.buildDocument(
                            projectName = project.title.ifBlank { "Study Notes" },
                            bodyContent = masterLatex
                        )
                        val typFile = File(baseDir, "main.typ")
                        typFile.writeText(fullTypst, Charsets.UTF_8)
                        com.example.utils.AppLogger.i("NoteGenWorker", "Successfully wrote full main.typ to ${typFile.absolutePath}")
                    } else {
                        val compilerRepo = LatexCompilerRepository(context)
                        val fullLatex = compilerRepo.buildFullLatex(project, masterLatex)
                        val texFile = File(baseDir, "main.tex")
                        texFile.writeText(fullLatex, Charsets.UTF_8)
                        com.example.utils.AppLogger.i("NoteGenWorker", "Successfully wrote full main.tex to ${texFile.absolutePath}")
                    }
                } catch (e: Exception) {
                    com.example.utils.AppLogger.e("NoteGenWorker", "Failed to write main.tex", e)
                }
            }
            
            // Mark project as Completed
            project?.let { projectDao.updateProject(it.copy(status = "Completed", lastUpdated = System.currentTimeMillis())) }
            
            setProgress(workDataOf(PROGRESS to totalTopics, TOTAL to totalTopics, CURRENT_TOPIC to "Finished"))
            showCompletedNotification("Generation completed for ${project?.title ?: "Project"}", projectId)
            com.example.utils.AppLogger.i("NoteGenWorker", "Finished generation for project $projectId")
            return Result.success()
        } catch (e: Exception) {
            com.example.utils.AppLogger.e("NoteGenWorker", "Fatal error in worker", e)
            e.printStackTrace()
            // Mark project as Failed
            project?.let { projectDao.updateProject(it.copy(status = "Failed", lastUpdated = System.currentTimeMillis())) }
            showCompletedNotification("Generation failed: ${e.message}", projectId)
            return Result.failure(workDataOf(ERROR to (e.message ?: "Unknown error")))
        }
    }

    private fun createForegroundInfo(progressText: String, progress: Int, total: Int, projectId: Int): ForegroundInfo {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("docmorph://note_generation/$projectId"), context, com.example.MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(context, projectId, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val notification = NotificationCompat.Builder(context, channelId)
            .setContentTitle("Generating Study Notes")
            .setContentText(progressText)
            .setSmallIcon(android.R.drawable.ic_popup_sync)
            .setOngoing(true)
            .setProgress(total, progress, false)
            .setContentIntent(pendingIntent)
            .build()
        
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(1, notification)
        }
    }

    private fun showCompletedNotification(message: String, projectId: Int) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("docmorph://notes_viewer/$projectId"), context, com.example.MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(context, projectId, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val notification = NotificationCompat.Builder(context, channelId)
            .setContentTitle("DocMorph Note Generation")
            .setContentText(message)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        notificationManager.notify(2, notification)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Note Generation",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows progress of note generation"
            }
            notificationManager.createNotificationChannel(channel)
        }
    }
}
