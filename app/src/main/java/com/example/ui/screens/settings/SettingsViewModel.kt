package com.example.ui.screens.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.datastore.AiSettings
import com.example.data.datastore.AiSettingsDataStore
import com.example.domain.models.AiProvider
import com.example.domain.models.ThemeMode
import com.example.data.network.AiNetworkClient
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val dataStore = AiSettingsDataStore(application)

    val settings: StateFlow<AiSettings?> = dataStore.aiSettingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    fun updateAi1Provider(provider: AiProvider) {
        viewModelScope.launch { dataStore.updateAi1Provider(provider) }
    }

    fun updateAi1Model(model: String) {
        viewModelScope.launch { dataStore.updateAi1Model(model) }
    }

    fun updateAi1ApiKey(apiKey: String) {
        viewModelScope.launch { dataStore.updateAi1ApiKey(apiKey) }
    }

    fun updateAi1Advanced(temperature: Float, maxTokens: Int, topP: Float) {
        viewModelScope.launch { dataStore.updateAi1Advanced(temperature, maxTokens, topP) }
    }

    fun updateAi2Provider(provider: AiProvider) {
        viewModelScope.launch { dataStore.updateAi2Provider(provider) }
    }

    fun updateAi2Model(model: String) {
        viewModelScope.launch { dataStore.updateAi2Model(model) }
    }

    fun updateAi2ApiKey(apiKey: String) {
        viewModelScope.launch { dataStore.updateAi2ApiKey(apiKey) }
    }

    fun updateAi2Advanced(temperature: Float, maxTokens: Int, topP: Float) {
        viewModelScope.launch { dataStore.updateAi2Advanced(temperature, maxTokens, topP) }
    }

    fun updateAi3Provider(provider: AiProvider) {
        viewModelScope.launch { dataStore.updateAi3Provider(provider) }
    }
    fun updateAi3Model(model: String) {
        viewModelScope.launch { dataStore.updateAi3Model(model) }
    }
    fun updateAi3ApiKey(apiKey: String) {
        viewModelScope.launch { dataStore.updateAi3ApiKey(apiKey) }
    }
    fun updateAi3Advanced(temperature: Float, maxTokens: Int, topP: Float) {
        viewModelScope.launch { dataStore.updateAi3Advanced(temperature, maxTokens, topP) }
    }

    fun updateStreamingEnabled(enabled: Boolean) {
        viewModelScope.launch { dataStore.updateStreamingEnabled(enabled) }
    }

    fun updateCacheEnabled(enabled: Boolean) {
        viewModelScope.launch { dataStore.updateCacheEnabled(enabled) }
    }

    fun updateContextPruningEnabled(enabled: Boolean) {
        viewModelScope.launch { dataStore.updateContextPruningEnabled(enabled) }
    }

    fun updateSystemPrompt(prompt: String) {
        viewModelScope.launch { dataStore.updateSystemPrompt(prompt) }
    }

    fun updateAutoCheckUpdates(enabled: Boolean) {
        viewModelScope.launch { dataStore.updateAutoCheckUpdates(enabled) }
    }

    fun updatePreReleaseUpdates(enabled: Boolean) {
        viewModelScope.launch { dataStore.updatePreReleaseUpdates(enabled) }
    }

    fun updatePromptNoteGeneration(prompt: String) {
        viewModelScope.launch { dataStore.updatePromptNoteGeneration(prompt) }
    }

    fun updatePromptMathSolver(prompt: String) {
        viewModelScope.launch { dataStore.updatePromptMathSolver(prompt) }
    }

    fun updatePromptLatexChat(prompt: String) {
        viewModelScope.launch { dataStore.updatePromptLatexChat(prompt) }
    }

    fun updatePromptNoteGenerationHsc(prompt: String) {
        viewModelScope.launch { dataStore.updatePromptNoteGenerationHsc(prompt) }
    }

    fun updatePromptBlueprint(prompt: String) {
        viewModelScope.launch { dataStore.updatePromptBlueprint(prompt) }
    }

    fun updatePdfEngine(engine: com.example.domain.models.PdfEngine) {
        viewModelScope.launch { dataStore.updatePdfEngine(engine) }
    }

    fun updatePromptLatexDebugger(prompt: String) {
        viewModelScope.launch { dataStore.updatePromptLatexDebugger(prompt) }
    }

    fun resetPromptsToDefault() {
        viewModelScope.launch { dataStore.resetPromptsToDefault() }
    }

    fun updateThemeMode(themeMode: ThemeMode) {
        viewModelScope.launch { dataStore.updateThemeMode(themeMode) }
    }

    fun updateGithubToken(token: String) {
        viewModelScope.launch { dataStore.updateGithubToken(token) }
    }

    fun saveCustomFont(uri: android.net.Uri) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val context = getApplication<Application>()
                val inputStream = context.contentResolver.openInputStream(uri) ?: return@launch
                val fontFile = java.io.File(context.filesDir, "custom_ui_font.ttf")
                inputStream.use { input ->
                    fontFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                // Also copy into filesDir/fonts/ so Typst automatically loads custom fonts
                val typstFontDir = java.io.File(context.filesDir, "fonts").apply { mkdirs() }
                val customTypstFont = java.io.File(typstFontDir, "custom_user_font.ttf")
                fontFile.copyTo(customTypstFont, overwrite = true)
                dataStore.updateCustomFontPath(fontFile.absolutePath)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun clearCustomFont() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val context = getApplication<Application>()
                val fontFile = java.io.File(context.filesDir, "custom_ui_font.ttf")
                if (fontFile.exists()) fontFile.delete()
                dataStore.updateCustomFontPath("")
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
    fun discoverModels(
        provider: AiProvider,
        apiKey: String,
        onResult: (Result<List<com.example.domain.services.ai.DiscoveredModel>>) -> Unit
    ) {
        viewModelScope.launch {
            val res = com.example.domain.services.ai.ModelDiscoveryService.fetchModels(provider, apiKey)
            onResult(res)
        }
    }

    fun testConnection(
        provider: String,
        model: String,
        apiKey: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val cleanKey = apiKey.replace(" ", "").ifBlank { com.example.BuildConfig.GEMINI_API_KEY }
        val lowerProvider = provider.lowercase()
        
        if (cleanKey.isEmpty() && !lowerProvider.contains("ollama") && !lowerProvider.contains("lm studio")) {
            onError("Please enter an API Key first.")
            return
        }

        viewModelScope.launch {
            try {
                val client = AiNetworkClient(
                    provider = provider,
                    apiKey = cleanKey,
                    model = model,
                    temperature = 0.7f
                )
                
                val isSuccess = client.testConnection()
                if (isSuccess) {
                    onSuccess()
                } else {
                    onError("Unknown error")
                }
            } catch (e: Throwable) {
                if (e is ClientRequestException) {
                    onError("API Error " + e.response.status.value + ": " + e.message)
                } else if (e is HttpRequestTimeoutException) {
                    onError("Request timed out: " + e.message)
                } else {
                    onError("NET Error: " + (e.message ?: "Unknown"))
                }
            }
        }
    }
}
