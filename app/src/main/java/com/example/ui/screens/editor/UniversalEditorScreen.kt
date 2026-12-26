package com.example.ui.screens.editor

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.domain.services.pdf.TermuxXeLaTeXBridge
import com.example.domain.services.pdf.TypstDocumentBuilder
import com.example.data.datastore.AiSettingsDataStore
import com.example.domain.services.pdf.TypstEngine
import kotlinx.coroutines.flow.first
import com.example.ui.components.LatexCodeEditor
import com.example.ui.components.glass.GlassCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class EditorMode(val label: String) {
    AUTO("Auto"),
    TYPST("Typst"),
    LATEX("LaTeX")
}

private val SAMPLE_TYPST = """= ভেক্টর পরিচিতি (Vector Intro)

*ভেক্টর রাশি:* যে সকল রাশির মান এবং দিক উভয়ই আছে তাকে ভেক্টর রাশি বলে।

#defbox(title: "সূত্র")[
  <<D>> arrow(R) = sqrt(P^2 + Q^2 + 2 P Q cos theta) <<D>>
]

#example(title: "উদাহরণ")[
  <<D>>P = 3<<D>>, <<D>>Q = 4<<D>> এবং <<D>>theta = 90 degree<<D>> হলে লব্ধি <<D>>R = sqrt(3^2 + 4^2) = 5<<D>>।
]""".replace("<<D>>", "$")

private const val SAMPLE_LATEX = """\documentclass[11pt,a4paper]{article}
\usepackage[a4paper,margin=1in]{geometry}
\usepackage{amsmath,amssymb}
\usepackage{fontspec}
\usepackage{polyglossia}
\setmainlanguage{bengali}
\setotherlanguage{english}
\setmainfont[Path=/data/data/com.termux/files/home/,Script=Bengali]{solaiman.ttf}
\newfontfamily\englishfont{DejaVu Serif}

\begin{document}
\section*{Quick Test}
ভেক্টর লব্ধির সূত্র:
\[
  R = \sqrt{P^2 + Q^2 + 2PQ\cos\theta}
\]
\end{document}"""

private fun detectEngine(mode: EditorMode, code: String): EditorMode {
    if (mode != EditorMode.AUTO) return mode
    return if (code.contains("\\documentclass") || code.contains("\\begin{document}")) {
        EditorMode.LATEX
    } else {
        EditorMode.TYPST
    }
}

private fun wrapLatexIfNeeded(code: String): String {
    if (code.contains("\\documentclass")) return code
    return """
        \documentclass[11pt,a4paper]{article}
        \usepackage[a4paper,margin=0.8in]{geometry}
        \usepackage{amsmath,amssymb,xcolor,booktabs,tcolorbox}
        \usepackage{fontspec}
        \usepackage{polyglossia}
        \setmainlanguage{bengali}
        \setotherlanguage{english}
        \setmainfont[
            Path=/data/data/com.termux/files/home/,
            Script=Bengali,
            AutoFakeBold=1.5,
            AutoFakeSlant=0.2
        ]{solaiman.ttf}
        \newfontfamily\englishfont{DejaVu Serif}
        \begin{document}
        $code
        \end{document}
    """.trimIndent()
}

private fun openPdf(context: Context, pdfFile: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Open PDF"))
    }.onFailure {
        Toast.makeText(context, "No PDF viewer found: ${it.message}", Toast.LENGTH_SHORT).show()
    }
}

private fun sharePdf(context: Context, pdfFile: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share PDF"))
    }.onFailure {
        Toast.makeText(context, "Share failed: ${it.message}", Toast.LENGTH_SHORT).show()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UniversalEditorScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var editorMode by remember { mutableStateOf(EditorMode.AUTO) }
    var wrapTemplate by remember { mutableStateOf(true) }
    var codeValue by remember { mutableStateOf(TextFieldValue(SAMPLE_TYPST)) }
    var isCompiling by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var lastPdf by remember { mutableStateOf<File?>(null) }
    var lastDurationMs by remember { mutableStateOf<Long?>(null) }
    var lastEngineUsed by remember { mutableStateOf<EditorMode?>(null) }

    val openFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    runCatching {
                        var name = "file"
                        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                            if (c.moveToFirst()) {
                                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                if (idx >= 0) name = c.getString(idx) ?: name
                            }
                        }
                        val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                            ?: throw IllegalStateException("Could not read selected file.")
                        name to text
                    }
                }
                loaded.onSuccess { (name, text) ->
                    codeValue = TextFieldValue(text)
                    errorMessage = null
                    editorMode = when {
                        name.endsWith(".typ", ignoreCase = true) -> EditorMode.TYPST
                        name.endsWith(".tex", ignoreCase = true) -> EditorMode.LATEX
                        else -> EditorMode.AUTO
                    }
                    Toast.makeText(context, "Loaded: $name", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(context, err.message ?: "Failed to open file", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val resolvedEngine = remember(editorMode, codeValue.text) {
        detectEngine(editorMode, codeValue.text)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Universal Editor", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(
                            "Target: ${resolvedEngine.label}${if (editorMode == EditorMode.AUTO) " (auto)" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            val pasted = clipboard.getText()?.text
                            if (!pasted.isNullOrBlank()) {
                                codeValue = TextFieldValue(pasted)
                                errorMessage = null
                                Toast.makeText(context, "Pasted from clipboard", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                            }
                        }
                    ) {
                        Icon(Icons.Default.ContentPaste, contentDescription = "Paste")
                    }
                    IconButton(
                        onClick = {
                            codeValue = TextFieldValue("")
                            errorMessage = null
                        }
                    ) {
                        Icon(Icons.Default.Clear, contentDescription = "Clear")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Engine mode chips + quick templates
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EditorMode.entries.forEach { mode ->
                    FilterChip(
                        selected = editorMode == mode,
                        onClick = { editorMode = mode },
                        label = { Text(mode.label) }
                    )
                }
                AssistChip(
                    onClick = { openFileLauncher.launch("*/*") },
                    label = { Text("Open File") }
                )
                AssistChip(
                    onClick = {
                        editorMode = EditorMode.TYPST
                        codeValue = TextFieldValue(SAMPLE_TYPST)
                        errorMessage = null
                    },
                    label = { Text("Typst Sample") }
                )
                AssistChip(
                    onClick = {
                        editorMode = EditorMode.LATEX
                        codeValue = TextFieldValue(SAMPLE_LATEX)
                        errorMessage = null
                    },
                    label = { Text("LaTeX Sample") }
                )
            }

            // Auto-wrap toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    if (resolvedEngine == EditorMode.TYPST) {
                        "Auto-wrap snippets with Kalpurush A4 template"
                    } else {
                        "Auto-wrap snippets with XeLaTeX preamble"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = wrapTemplate,
                    onCheckedChange = { wrapTemplate = it }
                )
            }

            // Code editor area
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                shape = RoundedCornerShape(14.dp),
                tonalElevation = 2.dp,
                color = MaterialTheme.colorScheme.surfaceContainerLowest
            ) {
                LatexCodeEditor(
                    value = codeValue,
                    onValueChange = { codeValue = it },
                    modifier = Modifier.fillMaxSize(),
                    fontSize = 13f
                )
            }

            // Status / success bar
            AnimatedVisibility(visible = lastPdf != null && errorMessage == null) {
                val pdf = lastPdf
                if (pdf != null) {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "PDF Ready (${lastEngineUsed?.label ?: ""})",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    buildString {
                                        if (lastDurationMs != null) append("${lastDurationMs} ms")
                                        append(" • ${pdf.length() / 1024} KB")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                FilledTonalButton(onClick = { openPdf(context, pdf) }) {
                                    Text("Open")
                                }
                                IconButton(onClick = { sharePdf(context, pdf) }) {
                                    Icon(Icons.Default.Share, contentDescription = "Share PDF")
                                }
                            }
                        }
                    }
                }
            }

            // Structured error log card
            AnimatedVisibility(visible = errorMessage != null) {
                val err = errorMessage.orEmpty()
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "Compile Error",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            TextButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(err))
                                    Toast.makeText(context, "Error log copied", Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Text("Copy Log")
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 140.dp)
                                .verticalScroll(rememberScrollState())
                                .background(
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                                    RoundedCornerShape(8.dp)
                                )
                                .padding(8.dp)
                        ) {
                            Text(
                                text = err,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }

            // Compile button
            Button(
                onClick = {
                    val raw = codeValue.text.trim()
                    if (raw.isEmpty()) {
                        errorMessage = "Editor is empty. Paste Typst or LaTeX code first."
                        return@Button
                    }
                    isCompiling = true
                    errorMessage = null
                    val target = detectEngine(editorMode, raw)

                    scope.launch {
                        val startNs = System.nanoTime()
                        val result = withContext(Dispatchers.IO) {
                            val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "universal_editor").apply { mkdirs() }
                            if (target == EditorMode.TYPST) {
                                val content = if (wrapTemplate && !raw.contains("#set page(")) {
                                    val primaryFont = AiSettingsDataStore(context).aiSettingsFlow.first().typstPrimaryFont
                                    TypstDocumentBuilder.buildDocument("Universal Editor", raw, primaryFont)
                                } else {
                                    raw
                                }
                                val typFile = File(dir, "main.typ").apply { writeText(content, Charsets.UTF_8) }
                                val outPdf = File(dir, "main.pdf")
                                TypstEngine.compile(context, typFile, outPdf).map { it.pdfFile }
                            } else {
                                val content = if (wrapTemplate) wrapLatexIfNeeded(raw) else raw
                                val texFile = File(dir, "main.tex").apply { writeText(content, Charsets.UTF_8) }
                                TermuxXeLaTeXBridge.compile(context = context, texFile = texFile)
                            }
                        }
                        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                        isCompiling = false
                        lastEngineUsed = target
                        lastDurationMs = elapsedMs

                        result.onSuccess { pdf ->
                            lastPdf = pdf
                            errorMessage = null
                        }.onFailure { err ->
                            lastPdf = null
                            errorMessage = err.message ?: "Compilation failed."
                        }
                    }
                },
                enabled = !isCompiling,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                if (isCompiling) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Compiling with ${resolvedEngine.label}...")
                } else {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Compile ${resolvedEngine.label} to PDF", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
