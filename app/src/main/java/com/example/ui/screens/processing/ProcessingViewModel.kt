package com.example.ui.screens.processing

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.domain.models.BlueprintSummary
import com.example.domain.services.worker.BlueprintWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString
import timber.log.Timber

enum class StepState {
    PENDING,
    IN_PROGRESS,
    COMPLETED,
    FAILED
}

data class ChecklistItem(
    val title: String,
    val state: StepState
)

data class ProcessingState(
    val projectTitle: String = "Lecture Note Extraction",
    val percentage: Int = 0,
    val checklist: List<ChecklistItem> = listOf(
        ChecklistItem("Extracting raw text via OCR", StepState.PENDING),
        ChecklistItem("Building Knowledge Blueprint", StepState.PENDING),
        ChecklistItem("Synthesizing Study Notes", StepState.PENDING),
        ChecklistItem("Generating Flashcards", StepState.PENDING)
    ),
    val blueprintSummary: BlueprintSummary? = null,
    val isFinished: Boolean = false,
    val workState: WorkInfo.State? = null,
    val errorMessage: String? = null
)

class ProcessingViewModel : ViewModel() {
    private val _state = MutableStateFlow(ProcessingState())
    val state: StateFlow<ProcessingState> = _state.asStateFlow()

    private var hasStarted = false
    private val jsonFormat = Json { ignoreUnknownKeys = true; isLenient = true }
    private var processingJob: kotlinx.coroutines.Job? = null

    fun startProcessing(context: Context, projectId: Int) {
        if (hasStarted) return
        hasStarted = true

        processingJob?.cancel()
        processingJob = viewModelScope.launch(Dispatchers.IO) {
            com.example.utils.AppLogger.i("ProcessingVM", "Starting processing for project $projectId")

            // Fast path: jump straight to Note Generation if a cached blueprint exists
            val cachedBlueprint = java.io.File(context.filesDir, "blueprints/blueprint_${projectId}.json")
            if (cachedBlueprint.exists() && cachedBlueprint.length() > 20L) {
                try {
                    val summary = jsonFormat.decodeFromString<BlueprintSummary>(cachedBlueprint.readText(Charsets.UTF_8))
                    com.example.utils.AppLogger.i("ProcessingVM", "Loaded cached blueprint for project $projectId — skipping AI call")
                    updateStepState(0, StepState.COMPLETED, 50)
                    updateStepState(1, StepState.COMPLETED, 100)
                    _state.update {
                        it.copy(
                            blueprintSummary = summary,
                            workState = WorkInfo.State.SUCCEEDED,
                            isFinished = true
                        )
                    }
                    return@launch
                } catch (e: Exception) {
                    Timber.w(e, "Cached blueprint corrupt, regenerating")
                    cachedBlueprint.delete()
                }
            }

            // Step 1: OCR Processing
            updateStepState(0, StepState.IN_PROGRESS, 25)
            delay(1500)
            updateStepState(0, StepState.COMPLETED, 50)

            // Step 2: Building Knowledge Blueprint (WorkManager)
            updateStepState(1, StepState.IN_PROGRESS, 50)

            val workManager = WorkManager.getInstance(context)
            val workName = "BlueprintGen_$projectId"

            val inputData = Data.Builder()
                .putInt("project_id", projectId)
                .build()

            val workRequest = OneTimeWorkRequestBuilder<BlueprintWorker>()
                .setInputData(inputData)
                .build()

            workManager.enqueueUniqueWork(
                workName,
                ExistingWorkPolicy.REPLACE,
                workRequest
            )

            // CRITICAL FIX: Safe observer without memory leaks
            launch(Dispatchers.Main) {
                workManager.getWorkInfoByIdLiveData(workRequest.id).observeForever(object : androidx.lifecycle.Observer<WorkInfo> {
                    override fun onChanged(workInfo: WorkInfo) {
                        if (workInfo != null) {
                            _state.update { it.copy(workState = workInfo.state) }

                            when (workInfo.state) {
                                WorkInfo.State.SUCCEEDED -> {
                                    // FIX 1: Read JSON from file to bypass 10KB Data limit
                                    val fileName = workInfo.outputData.getString("blueprint_file")
                                    if (!fileName.isNullOrEmpty()) {
                                        try {
                                            val persistentFile = java.io.File(context.filesDir, "blueprints/$fileName")
                                            val tempFile = if (persistentFile.exists()) persistentFile else java.io.File(context.cacheDir, fileName)
                                            val summaryJson = tempFile.readText(Charsets.UTF_8)
                                            
                                            val summary = jsonFormat.decodeFromString<BlueprintSummary>(summaryJson)
                                            _state.update { it.copy(blueprintSummary = summary) }
                                            updateStepState(1, StepState.COMPLETED, 100)
                                            _state.update { it.copy(isFinished = true) }
                                        } catch (e: Exception) {
                                            Timber.e(e, "Failed to parse BlueprintSummary from file")
                                            updateStepState(1, StepState.FAILED, 75)
                                        }
                                    } else {
                                         updateStepState(1, StepState.FAILED, 75)
                                    }
                                    // Remove observer when done!
                                    workManager.getWorkInfoByIdLiveData(workRequest.id).removeObserver(this)
                                }
                                WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> {
                                    val error = workInfo.outputData.getString("error") ?: "Processing failed"
                                    _state.update { it.copy(errorMessage = error) }
                                    updateStepState(1, StepState.FAILED, 75)
                                    // Remove observer when done!
                                    workManager.getWorkInfoByIdLiveData(workRequest.id).removeObserver(this)
                                }
                                else -> {
                                    // Running or enqueued
                                }
                            }
                        }
                    }
                })
            }
        }
    }

    fun retry(context: Context, projectId: Int) {
        hasStarted = false
        _state.update { ProcessingState() }
        startProcessing(context, projectId)
    }

    private fun updateStepState(index: Int, state: StepState, percentage: Int) {
        _state.update { currentState ->
            val updatedChecklist = currentState.checklist.toMutableList().apply {
                this[index] = this[index].copy(state = state)
            }
            currentState.copy(
                checklist = updatedChecklist,
                percentage = percentage
            )
        }
    }

    fun cancelProcessing(context: Context, projectId: Int) {
        processingJob?.cancel()
        processingJob = null
        try {
            val workManager = WorkManager.getInstance(context)
            workManager.cancelUniqueWork("BlueprintGen_$projectId")
        } catch (e: Exception) {
            e.printStackTrace()
        }
        updateStepState(1, StepState.FAILED, 0)
    }
}