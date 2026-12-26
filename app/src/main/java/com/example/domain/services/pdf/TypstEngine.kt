package com.example.domain.services.pdf

import android.content.Context
import com.example.utils.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

data class TypstCompileResult(
    val pdfFile: File,
    val durationMs: Long,
    val warningOutput: String = ""
)

object TypstEngine {
    private const val TAG = "TypstEngine"
    private const val BINARY_NAME = "libtypst.so"
    private const val COMPILE_TIMEOUT_SECONDS = 60L

    fun getBinaryFile(context: Context): File {
        return File(context.applicationInfo.nativeLibraryDir, BINARY_NAME)
    }

    fun isAvailable(context: Context): Boolean {
        val bin = getBinaryFile(context)
        return bin.exists() && bin.canExecute()
    }

    /**
     * Copies bundled fonts from assets/fonts/ to filesDir/fonts/ once so Typst
     * can load Kalpurush (Bengali) and Baskervville (English) offline.
     */
    private fun isValidFontFile(file: File): Boolean {
        if (!file.exists() || file.length() < 1024L) return false
        return runCatching {
            val hdr = ByteArray(4)
            file.inputStream().use { if (it.read(hdr) != 4) return false }
            val isTtf = hdr[0] == 0x00.toByte() && hdr[1] == 0x01.toByte() && hdr[2] == 0x00.toByte() && hdr[3] == 0x00.toByte()
            val sig = String(hdr, Charsets.US_ASCII)
            isTtf || sig == "OTTO" || sig == "true" || sig == "ttcf"
        }.getOrDefault(false)
    }

    fun ensureFonts(context: Context): File {
        val fontDir = File(context.filesDir, "fonts").apply { mkdirs() }
        val assetManager = context.assets
        runCatching {
            // Remove any previously copied corrupt font files (e.g., HTML saved as .ttf)
            fontDir.listFiles()?.forEach { f ->
                if (!isValidFontFile(f)) {
                    AppLogger.w(TAG, "Removing invalid font file: ${f.name}")
                    f.delete()
                }
            }
            val fontFiles = assetManager.list("fonts") ?: emptyArray()
            for (name in fontFiles) {
                if (!name.endsWith(".ttf", true) && !name.endsWith(".otf", true) && !name.endsWith(".ttc", true)) continue
                val outFile = File(fontDir, name)
                if (!isValidFontFile(outFile)) {
                    assetManager.open("fonts/$name").use { input ->
                        outFile.outputStream().use { output -> input.copyTo(output) }
                    }
                    if (!isValidFontFile(outFile)) {
                        AppLogger.w(TAG, "Skipped invalid bundled font: $name")
                        outFile.delete()
                    } else {
                        AppLogger.i(TAG, "Copied bundled font: $name (${outFile.length()} bytes)")
                    }
                }
            }
        }.onFailure { e ->
            AppLogger.e(TAG, "Failed to copy bundled fonts", e)
        }
        return fontDir
    }

    suspend fun compile(
        context: Context,
        typFile: File,
        outputPdf: File = File(typFile.parentFile, "${typFile.nameWithoutExtension}.pdf")
    ): Result<TypstCompileResult> = withContext(Dispatchers.IO) {
        runCatching {
            val bin = getBinaryFile(context)
            require(bin.exists()) {
                "Bundled Typst binary not found at ${bin.absolutePath}. Rebuild APK via GitHub Actions."
            }
            require(bin.canExecute()) {
                "Typst binary is not executable at ${bin.absolutePath}."
            }
            require(typFile.exists()) {
                "Typst source file not found: ${typFile.absolutePath}"
            }

            val fontDir = ensureFonts(context)
            val fontsList = fontDir.listFiles()?.joinToString(", ") { it.name } ?: "none"
            AppLogger.i(TAG, "Compiling ${typFile.name} (fonts: [$fontsList])")

            val startNs = System.nanoTime()
            val cmd = listOf(
                bin.absolutePath,
                "compile",
                "--font-path", fontDir.absolutePath,
                typFile.absolutePath,
                outputPdf.absolutePath
            )

            val pb = ProcessBuilder(cmd)
                .directory(typFile.parentFile ?: context.filesDir)
                .redirectErrorStream(false)
            pb.environment()["TYPST_FONT_PATHS"] = fontDir.absolutePath
            val process = pb.start()

            val stderrText = process.errorStream.bufferedReader().readText()
            val finished = process.waitFor(COMPILE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                throw IllegalStateException("Typst compilation timed out after ${COMPILE_TIMEOUT_SECONDS}s.")
            }

            val exitCode = process.exitValue()
            val durationMs = (System.nanoTime() - startNs) / 1_000_000L

            if (exitCode != 0 || !outputPdf.exists() || outputPdf.length() < 100L) {
                val errLog = File(typFile.parentFile, "compile_error.log")
                runCatching { errLog.writeText(stderrText, Charsets.UTF_8) }
                val shortErr = formatError(stderrText, typFile)
                AppLogger.e(TAG, "Typst failed (exit=$exitCode, ${durationMs}ms):\n$shortErr")
                throw IllegalStateException("Typst Error (exit $exitCode):\n$shortErr")
            }

            AppLogger.i(TAG, "Typst compiled OK in ${durationMs}ms (${outputPdf.length()} bytes)")
            TypstCompileResult(outputPdf, durationMs, stderrText.trim())
        }
    }

    /**
     * Quick offline self-test verifying libtypst.so + Bengali font shaping + math output.
     */
    suspend fun runSelfTest(context: Context): Result<TypstCompileResult> = withContext(Dispatchers.IO) {
        val testDir = File(context.cacheDir, "typst_selftest").apply { mkdirs() }
        val testTyp = File(testDir, "test_typst.typ")
        val testPdf = File(testDir, "test_typst.pdf")
        testTyp.writeText(
            """
            #set page(paper: "a4", margin: 2cm)
            #set text(font: ("Kalpurush", "Baskervville"), size: 11pt, lang: "bn")
            = Typst সেল্ফ টেস্ট
            হল ভোল্টেজ: $ V_H = (I B) / (n q w) $
            """.trimIndent(),
            Charsets.UTF_8
        )
        compile(context, testTyp, testPdf)
    }

    private fun formatError(stderr: String, sourceFile: File): String {
        val trimmed = stderr.trim()
        if (trimmed.isEmpty()) return "Unknown Typst error (empty stderr)."

        // Save full raw stderr for offline inspection
        runCatching {
            val logDir = File(sourceFile.parentFile, "logs").apply { mkdirs() }
            File(logDir, "last_typst_error.log").writeText(trimmed, Charsets.UTF_8)
        }

        val lines = if (sourceFile.exists()) {
            runCatching { sourceFile.readLines(Charsets.UTF_8) }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        // Parse structured errors: "error: <msg>" followed by location ":line:col"
        val errRegex = Regex("""(?m)^error:\s*(.+)$\s*┌─\s*[^\n]+?:(\d+):(\d+)""")
        val matches = errRegex.findAll(trimmed).toList()

        if (matches.isEmpty()) {
            return trimmed.lineSequence().take(8).joinToString("\n").take(600)
        }

        val shown = matches.take(5)
        return buildString {
            append("Typst failed with ${matches.size} error${if (matches.size > 1) "s" else ""}:\n")
            shown.forEachIndexed { idx, m ->
                val msg = m.groupValues[1].trim()
                val lineNum = m.groupValues[2].toIntOrNull()
                val colNum = m.groupValues[3]
                append("${idx + 1}. [line ${lineNum ?: "?"}:$colNum] $msg")
                if (lineNum != null && lineNum in 1..lines.size) {
                    append("\n   >> ${lines[lineNum - 1].trim().take(120)}")
                }
                append("\n")
            }
            if (matches.size > shown.size) {
                append("...and ${matches.size - shown.size} more (saved to logs/last_typst_error.log)")
            }
        }.trim()
    }
}
