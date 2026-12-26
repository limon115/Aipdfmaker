package com.example.ui.components.glass

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.datastore.AiSettingsDataStore
import com.example.domain.models.PdfEngine
import com.example.domain.services.pdf.TypstEngine
import com.example.domain.services.pdf.TypstFontInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

@Composable
fun PdfEngineCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dataStore = remember { AiSettingsDataStore(context.applicationContext) }
    val settings by dataStore.aiSettingsFlow.collectAsStateWithLifecycle(initialValue = null)
    val activeEngine = settings?.pdfEngine ?: PdfEngine.XELATEX
    val isTypstReady = remember(context) { TypstEngine.isAvailable(context) }

    var isTesting by remember { mutableStateOf(false) }
    val selectedFont = settings?.typstPrimaryFont ?: ""
    var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var showFonts by remember { mutableStateOf(false) }
    var fonts by remember { mutableStateOf<List<TypstFontInfo>>(emptyList()) }
    fun refreshFonts() { scope.launch { fonts = withContext(Dispatchers.IO) { TypstEngine.listAvailableFonts(context) } } }
    LaunchedEffect(activeEngine) { if (activeEngine == PdfEngine.TYPST) refreshFonts() }
    val pickFont = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            withContext(Dispatchers.IO) { TypstEngine.importCustomFont(context, uri) }.onSuccess {
                dataStore.updateTypstPrimaryFont(it.familyName); refreshFonts()
                Toast.makeText(context, "Added: ${it.familyName}", Toast.LENGTH_SHORT).show()
            }.onFailure { Toast.makeText(context, it.message ?: "Import failed", Toast.LENGTH_LONG).show() }
        }
    }

    GlassCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.Bolt,
                    contentDescription = "PDF Engine",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "PDF Engine",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = activeEngine.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (activeEngine == PdfEngine.TYPST) {
                    Surface(
                        color = if (isTypstReady) Color(0xFF16A34A).copy(alpha = 0.16f)
                        else MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = if (isTypstReady) "READY" else "MISSING",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isTypstReady) Color(0xFF16A34A)
                            else MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PdfEngine.entries.forEach { engine ->
                    val selected = engine == activeEngine
                    FilterChip(
                        selected = selected,
                        onClick = {
                            scope.launch { dataStore.updatePdfEngine(engine) }
                            testResult = null
                        },
                        label = {
                            Text(
                                text = engine.displayName,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (activeEngine == PdfEngine.TYPST) {
                OutlinedButton(
                    onClick = { refreshFonts(); showFonts = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Typst Fonts (${fonts.size}): ${selectedFont.ifBlank { "Auto" }}", maxLines = 1, overflow = TextOverflow.Ellipsis) }

                OutlinedButton(
                    onClick = {
                        isTesting = true
                        testResult = null
                        scope.launch {
                            val res = TypstEngine.runSelfTest(context)
                            isTesting = false
                            testResult = res.fold(
                                onSuccess = { true to "Typst OK (${it.durationMs} ms)" },
                                onFailure = { false to (it.message ?: "Typst self-test failed") }
                            )
                        }
                    },
                    enabled = !isTesting,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Testing Typst...")
                    } else {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Run Typst Self-Test")
                    }
                }

                testResult?.let { (ok, msg) ->
                    Surface(
                        color = if (ok) Color(0xFF16A34A).copy(alpha = 0.12f)
                        else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (ok) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = if (ok) Color(0xFF16A34A) else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (ok) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }
        }
    }

    if (showFonts) {
        AlertDialog(
            onDismissRequest = { showFonts = false },
            title = { Text("Typst Fonts", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { pickFont.launch("*/*") }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Add Font (.ttf / .otf)")
                    }
                    Row(Modifier.fillMaxWidth().clickable { scope.launch { dataStore.updateTypstPrimaryFont("") } }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selectedFont.isBlank(), { scope.launch { dataStore.updateTypstPrimaryFont("") } })
                        Text("Default Stack (Auto)", fontWeight = FontWeight.Medium)
                    }
                    HorizontalDivider()
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 260.dp)) {
                        items(fonts, key = { it.fileName }) { f ->
                            val sel = selectedFont.equals(f.familyName, true)
                            Row(Modifier.fillMaxWidth().clickable { scope.launch { dataStore.updateTypstPrimaryFont(f.familyName) } }, verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(sel, { scope.launch { dataStore.updateTypstPrimaryFont(f.familyName) } })
                                Column(Modifier.weight(1f)) {
                                    Text(f.familyName, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${f.fileName} (${f.sizeKb} KB)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                }
                                IconButton(onClick = { scope.launch { withContext(Dispatchers.IO) { TypstEngine.deleteFont(context, f.fileName) }; if (sel) dataStore.updateTypstPrimaryFont(""); refreshFonts() } }) {
                                    Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showFonts = false }) { Text("Done") } }
        )
    }
}
