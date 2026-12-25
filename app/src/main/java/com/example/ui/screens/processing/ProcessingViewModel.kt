package com.example.ui.screens.processing

import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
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
    val projectTitle: String = "Knowledge Blueprint",
    val percentage: Int = 0,
    val statusMessage: String = "Preparing project...",
    val checklist: List<ChecklistItem> = listOf(
        ChecklistItem("Load project source text", StepState.PENDING),
        ChecklistItem("Generate blueprint with AI", StepState.PENDING),
        ChecklistItem("Save blueprint cache", StepState.PENDING)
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
    private var activeLiveData: LiveData<List<WorkInfo>>? = null
    private var activeObserver: Observer<List<WorkInfo>>? = null

    private fun detachObserver() {
        val ld = activeLiveData
        val obs = activeObserver
        if (ld != null && obs != null) {
            ld.removeObserver(obs)
        }
        activeLiveData = null
        activeObserver = null
    }

    fun startProcessing(context: Context, projectId: Int, forceRegenerate: Boolean = false) {
        if (hasStarted) return
        hasStarted = true
        val appContext = context.applicationContext

        processingJob?.cancel()
        processingJob = viewModelScope.launch(Dispatchers.IO) {
            com.example.utils.AppLogger.i("ProcessingVM", "Starting processing for project $projectId")

            // Fast path: jump straight to Note Generation if a cached blueprint exists
            if (!forceRegenerate) {
                val cachedBlueprint = java.io.File(appContext.filesDir, "blueprints/blueprint_${projectId}.json")
                if (cachedBlueprint.exists() && cachedBlueprint.length() > 20L) {
                    try {
                        val summary = jsonFormat.decodeFromString<BlueprintSummary>(cachedBlueprint.readText(Charsets.UTF_8))
                        com.example.utils.AppLogger.i("ProcessingVM", "Loaded cached blueprint for project $projectId — skipping AI call")
                        _state.update { cur ->
                            cur.copy(
                                blueprintSummary = summary,
                                percentage = 100,
                                statusMessage = "Loaded cached blueprint",
                                checklist = cur.checklist.map { it.copy(state = StepState.COMPLETED) },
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
            }

            updateStepState(0, StepState.IN_PROGRESS, 5)
            _state.update { it.copy(statusMessage = "Connecting to blueprint worker...") }

            val workManager = WorkManager.getInstance(appContext)
            val workName = "BlueprintGen_$projectId"

            val inputData = Data.Builder()
                .putInt("project_id", projectId)
                .build()

            val workRequest = OneTimeWorkRequestBuilder<BlueprintWorker>()
                .setInputData(inputData)
                .build()

            workManager.enqueueUniqueWork(
                workName,
                if (forceRegenerate) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                workRequest
            )

            launch(Dispatchers.Main) {
                detachObserver()
                val liveData = workManager.getWorkInfosForUniqueWorkLiveData(workName)
                val observer = Observer<List<WorkInfo>> { workInfos ->
                    val workInfo = workInfos?.firstOrNull() ?: return@Observer
                    val realStep = workInfo.progress.getInt(BlueprintWorker.KEY_STEP, -1)
                    val realPercent = workInfo.progress.getInt(BlueprintWorker.KEY_PERCENT, -1)
                    val realMsg = workInfo.progress.getString(BlueprintWorker.KEY_MESSAGE)

                    _state.update { cur ->
                        val updatedList = if (realStep in cur.checklist.indices) {
                            cur.checklist.mapIndexed { idx, item ->
                                when {
                                    idx < realStep -> item.copy(state = StepState.COMPLETED)
                                    idx == realStep -> item.copy(state = StepState.IN_PROGRESS)
                                    else -> item.copy(state = StepState.PENDING)
                                }
                            }
                        } else cur.checklist
                        cur.copy(
                            workState = workInfo.state,
                            percentage = if (realPercent >= 0) realPercent else cur.percentage,
                            statusMessage = realMsg ?: cur.statusMessage,
                            checklist = updatedList
                        )
                    }

                    when (workInfo.state) {
                        WorkInfo.State.SUCCEEDED -> {
                            val fileName = workInfo.outputData.getString("blueprint_file")
                            if (!fileName.isNullOrEmpty()) {
                                try {
                                    val persistentFile = java.io.File(appContext.filesDir, "blueprints/$fileName")
                                    val tempFile = if (persistentFile.exists()) persistentFile else java.io.File(appContext.cacheDir, fileName)
                                    val summaryJson = tempFile.readText(Charsets.UTF_8)
                                    val summary = jsonFormat.decodeFromString<BlueprintSummary>(summaryJson)
                                    _state.update { cur ->
                                        cur.copy(
                                            blueprintSummary = summary,
                                            percentage = 100,
                                            statusMessage = "Blueprint ready",
                                            checklist = cur.checklist.map { it.copy(state = StepState.COMPLETED) },
                                            isFinished = true
                                        )
                                    }
                                } catch (e: Exception) {
                                    Timber.e(e, "Failed to parse BlueprintSummary from file")
                                    _state.update { it.copy(errorMessage = "Failed to load blueprint.") }
                                    updateStepState(1, StepState.FAILED, 75)
                                }
                            } else {
                                _state.update { it.copy(errorMessage = "Blueprint output missing.") }
                                updateStepState(1, StepState.FAILED, 75)
                            }
                            detachObserver()
                        }
                        WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> {
                            val error = workInfo.outputData.getString("error") ?: "Processing failed"
                            _state.update { it.copy(errorMessage = error) }
                            updateStepState(1, StepState.FAILED, 75)
                            detachObserver()
                        }
                        else -> {}
                    }
                }
                activeLiveData = liveData
                activeObserver = observer
                liveData.observeForever(observer)
            }
        }
    }

    fun retry(context: Context, projectId: Int) {
        detachObserver()
        hasStarted = false
        _state.update { ProcessingState() }
        startProcessing(context, projectId, forceRegenerate = true)
    }

    private fun updateStepState(index: Int, state: StepState, percentage: Int) {
        _state.update { currentState ->
            val updatedChecklist = currentState.checklist.toMutableList().apply {
                if (index in indices) {
                    this[index] = this[index].copy(state = state)
                }
            }
            currentState.copy(
                checklist = updatedChecklist,
                percentage = percentage
            )
        }
    }

    fun cancelProcessing(context: Context, projectId: Int) {
        detachObserver()
        processingJob?.cancel()
        processingJob = null
        try {
            val workManager = WorkManager.getInstance(context.applicationContext)
            workManager.cancelUniqueWork("BlueprintGen_$projectId")
        } catch (e: Exception) {
            e.printStackTrace()
        }
        updateStepState(1, StepState.FAILED, 0)
    }

    override fun onCleared() {
        detachObserver()
        processingJob?.cancel()
        super.onCleared()
    }
}
