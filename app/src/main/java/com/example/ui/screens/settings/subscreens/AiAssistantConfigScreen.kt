package com.example.ui.screens.settings.subscreens

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.models.AiProvider
import com.example.domain.services.ai.DiscoveredModel
import com.example.ui.components.glass.GlassBackground
import com.example.ui.components.glass.GlassCard
import com.example.ui.screens.settings.SettingsViewModel
import kotlinx.coroutines.delay
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAssistantConfigScreen(
    aiIndex: Int,
    viewModel: SettingsViewModel,
    onNavigateToProviderSelection: (aiIndex: Int) -> Unit,
    onNavigateBack: () -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scroll = rememberScrollState()

    val title = when (aiIndex) {
        1 -> "AI #1 – Blueprint Builder"
        2 -> "AI #2 – Note Generator"
        else -> "AI #3 – LaTeX Debugger"
    }
    val subtitle = when (aiIndex) {
        1 -> "Extracts document hierarchies, PDF roadmaps, and study outlines."
        2 -> "Drafts rigorous LaTeX notes, derivations, tables, and diagrams."
        else -> "Diagnoses compilation logs and patches broken LaTeX syntax."
    }
    val accent = when (aiIndex) {
        1 -> Color(0xFFF59E0B)
        2 -> Color(0xFF6366F1)
        else -> Color(0xFF14B8A6)
    }
    val slotIcon = when (aiIndex) {
        1 -> Icons.Default.AutoAwesome
        2 -> Icons.Default.Description
        else -> Icons.Default.BugReport
    }

    val provider = when (aiIndex) {
        1 -> settings?.ai1Provider ?: AiProvider.GOOGLE_GEMINI
        2 -> settings?.ai2Provider ?: AiProvider.GOOGLE_GEMINI
        else -> settings?.ai3Provider ?: AiProvider.GOOGLE_GEMINI
    }
    val savedKey = when (aiIndex) {
        1 -> settings?.ai1ApiKey.orEmpty()
        2 -> settings?.ai2ApiKey.orEmpty()
        else -> settings?.ai3ApiKey.orEmpty()
    }
    val savedModel = when (aiIndex) {
        1 -> settings?.ai1Model.orEmpty()
        2 -> settings?.ai2Model.orEmpty()
        else -> settings?.ai3Model.orEmpty()
    }
    val savedTemp = when (aiIndex) {
        1 -> settings?.ai1Temperature ?: 0.5f
        2 -> settings?.ai2Temperature ?: 0.7f
        else -> settings?.ai3Temperature ?: 0.2f
    }
    val savedTopP = when (aiIndex) {
        1 -> settings?.ai1TopP ?: 0.95f
        2 -> settings?.ai2TopP ?: 1.0f
        else -> settings?.ai3TopP ?: 0.9f
    }
    val savedMaxTokens = when (aiIndex) {
        1 -> settings?.ai1MaxTokens ?: 2048
        2 -> settings?.ai2MaxTokens ?: 2048
        else -> settings?.ai3MaxTokens ?: 2048
    }

    var apiKeyText by remember(aiIndex, savedKey) { mutableStateOf(savedKey) }
    var modelText by remember(aiIndex, savedModel) { mutableStateOf(savedModel) }
    var showKey by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var discoveredModels by remember { mutableStateOf<List<DiscoveredModel>>(emptyList()) }
    var isFetchingModels by remember { mutableStateOf(false) }
    var fetchError by remember { mutableStateOf<String?>(null) }
    var isTesting by remember { mutableStateOf(false) }
    var temp by remember(aiIndex, savedTemp) { mutableFloatStateOf(savedTemp) }
    var topP by remember(aiIndex, savedTopP) { mutableFloatStateOf(savedTopP) }
    var maxTokensText by remember(aiIndex, savedMaxTokens) { mutableStateOf(savedMaxTokens.toString()) }

    fun saveKey(v: String) = when (aiIndex) {
        1 -> viewModel.updateAi1ApiKey(v)
        2 -> viewModel.updateAi2ApiKey(v)
        else -> viewModel.updateAi3ApiKey(v)
    }
    fun saveModel(v: String) = when (aiIndex) {
        1 -> viewModel.updateAi1Model(v)
        2 -> viewModel.updateAi2Model(v)
        else -> viewModel.updateAi3Model(v)
    }
    fun saveParams(t: Float, m: Int, p: Float) = when (aiIndex) {
        1 -> viewModel.updateAi1Advanced(t, m, p)
        2 -> viewModel.updateAi2Advanced(t, m, p)
        else -> viewModel.updateAi3Advanced(t, m, p)
    }
    fun fetchNow(keyToUse: String) {
        val isLocal = provider == AiProvider.OLLAMA || provider == AiProvider.LM_STUDIO
        if (keyToUse.trim().length < 6 && !isLocal) return
        isFetchingModels = true; fetchError = null
        viewModel.discoverModels(provider, keyToUse) { res ->
            isFetchingModels = false
            res.onSuccess { list ->
                discoveredModels = list
                if (modelText.isBlank() && list.isNotEmpty()) {
                    modelText = list.first().id; saveModel(list.first().id)
                }
            }.onFailure { e ->
                discoveredModels = emptyList()
                fetchError = e.message ?: "Could not fetch models"
            }
        }
    }

    LaunchedEffect(provider, apiKeyText) {
        val isLocal = provider == AiProvider.OLLAMA || provider == AiProvider.LM_STUDIO
        if (apiKeyText.trim().length >= 12 || isLocal) {
            delay(500L)
            fetchNow(apiKeyText)
        }
    }

    val filteredModels = remember(discoveredModels, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) discoveredModels
        else discoveredModels.filter { it.id.contains(q, true) || it.displayName.contains(q, true) }
    }

    GlassBackground(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
                )
            },
            containerColor = Color.Transparent
        ) { pad ->
            Column(
                Modifier.fillMaxSize().padding(pad).verticalScroll(scroll).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Role Header Card
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Surface(color = accent.copy(alpha = 0.16f), shape = RoundedCornerShape(14.dp), modifier = Modifier.size(48.dp)) {
                            Box(contentAlignment = Alignment.Center) { Icon(slotIcon, null, tint = accent, modifier = Modifier.size(24.dp)) }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                // 1. Provider & API Key Card (placed FIRST so models auto-fetch on paste)
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("PROVIDER & API KEY", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Text("AI Provider", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(provider.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            }
                            FilledTonalButton(onClick = { onNavigateToProviderSelection(aiIndex) }, shape = RoundedCornerShape(10.dp)) {
                                Text("Change"); Spacer(Modifier.width(4.dp)); Icon(Icons.Default.ArrowDropDown, null, Modifier.size(18.dp))
                            }
                        }

                        OutlinedTextField(
                            value = apiKeyText,
                            onValueChange = { apiKeyText = it; saveKey(it) },
                            label = { Text("API Key") },
                            placeholder = { Text("Paste API key to auto-load models...") },
                            singleLine = true,
                            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                Row {
                                    IconButton(onClick = {
                                        val pasted = clipboard.getText()?.text.orEmpty()
                                        if (pasted.isNotBlank()) {
                                            apiKeyText = pasted.trim(); saveKey(pasted.trim())
                                            fetchNow(pasted.trim())
                                        }
                                    }) { Icon(Icons.Default.ContentPaste, "Paste key") }
                                    IconButton(onClick = { showKey = !showKey }) {
                                        Icon(if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, "Toggle visibility")
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            when {
                                isFetchingModels -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                    Text("Fetching models...", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                fetchError != null -> Text(fetchError!!, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                                discoveredModels.isNotEmpty() -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
                                    Text("Key valid · ${discoveredModels.size} models fetched", style = MaterialTheme.typography.labelSmall, color = Color(0xFF10B981), fontWeight = FontWeight.SemiBold)
                                }
                                else -> Text("Paste your key to auto-discover models", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { fetchNow(apiKeyText) }, enabled = !isFetchingModels) {
                                Icon(Icons.Default.Refresh, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Refresh", fontSize = 12.sp)
                            }
                        }
                    }
                }

                // 2. Select Model Card (auto-populated from API)
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("SELECT MODEL", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            if (discoveredModels.isNotEmpty()) {
                                Surface(color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f), shape = RoundedCornerShape(8.dp)) {
                                    Text("Auto-fetched", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                                }
                            }
                        }

                        if (discoveredModels.isNotEmpty()) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Search models...") },
                                leadingIcon = { Icon(Icons.Default.Search, null, Modifier.size(18.dp)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                filteredModels.take(12).forEach { m ->
                                    val selected = modelText == m.id
                                    Surface(
                                        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else Color.Transparent,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth().clickable { modelText = m.id; saveModel(m.id) }
                                    ) {
                                        Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            RadioButton(selected = selected, onClick = { modelText = m.id; saveModel(m.id) })
                                            Text(m.id, style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            m.badge?.let { badge ->
                                                val bc = when (badge) {
                                                    "Recommended" -> MaterialTheme.colorScheme.primary
                                                    "Reasoning" -> Color(0xFF7C3AED)
                                                    else -> Color(0xFF0D9488)
                                                }
                                                Surface(color = bc.copy(alpha = 0.16f), shape = RoundedCornerShape(6.dp)) {
                                                    Text(badge, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = bc, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                                if (filteredModels.size > 12) {
                                    Text("+${filteredModels.size - 12} more — refine search above", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp))
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = modelText,
                                onValueChange = { modelText = it; saveModel(it) },
                                label = { Text("Model Name (manual fallback)") },
                                placeholder = { Text("e.g. gemini-2.5-flash") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                    }
                }

                // 3. Model Parameters + Test Connection Card
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("MODEL PARAMETERS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Temperature", style = MaterialTheme.typography.bodyMedium)
                            Text(String.format(Locale.US, "%.2f", temp), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                        Slider(value = temp, onValueChange = { temp = it }, valueRange = 0f..1.5f, onValueChangeFinished = { saveParams(temp, maxTokensText.toIntOrNull() ?: 2048, topP) })

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Top P (Nucleus Sampling)", style = MaterialTheme.typography.bodyMedium)
                            Text(String.format(Locale.US, "%.2f", topP), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                        Slider(value = topP, onValueChange = { topP = it }, valueRange = 0.1f..1f, onValueChangeFinished = { saveParams(temp, maxTokensText.toIntOrNull() ?: 2048, topP) })

                        OutlinedTextField(
                            value = maxTokensText,
                            onValueChange = {
                                maxTokensText = it.filter { c -> c.isDigit() }
                                maxTokensText.toIntOrNull()?.let { mt -> saveParams(temp, mt, topP) }
                            },
                            label = { Text("Max Output Tokens") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )

                        Button(
                            onClick = {
                                isTesting = true
                                viewModel.testConnection(
                                    provider = provider.displayName,
                                    model = modelText,
                                    apiKey = apiKeyText,
                                    onSuccess = {
                                        isTesting = false
                                        Toast.makeText(context, "Connection successful!", Toast.LENGTH_SHORT).show()
                                    },
                                    onError = { err ->
                                        isTesting = false
                                        Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                                    }
                                )
                            },
                            enabled = !isTesting,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (isTesting) { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary); Spacer(Modifier.width(8.dp)) }
                            Text(if (isTesting) "Testing..." else "Test Connection")
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
