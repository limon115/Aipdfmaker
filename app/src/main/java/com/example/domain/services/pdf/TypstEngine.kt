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
    fun ensureFonts(context: Context): File {
        val fontDir = File(context.filesDir, "fonts").apply { mkdirs() }
        val assetManager = context.assets
        runCatching {
            val fontFiles = assetManager.list("fonts") ?: emptyArray()
            for (name in fontFiles) {
                val outFile = File(fontDir, name)
                if (!outFile.exists() || outFile.length() == 0L) {
                    assetManager.open("fonts/$name").use { input ->
                        outFile.outputStream().use { output -> input.copyTo(output) }
                    }
                    AppLogger.i(TAG, "Copied bundled font: $name (${outFile.length()} bytes)")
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

            val process = ProcessBuilder(cmd)
                .directory(typFile.parentFile ?: context.filesDir)
                .redirectErrorStream(false)
                .start()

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
        val lineMatch = Regex(""":(\d+):(\d+):""").find(trimmed)
        if (lineMatch != null && sourceFile.exists()) {
            val lineNum = lineMatch.groupValues[1].toIntOrNull() ?: return trimmed.take(600)
            val lines = runCatching { sourceFile.readLines(Charsets.UTF_8) }.getOrDefault(emptyList())
            if (lineNum in 1..lines.size) {
                val from = (lineNum - 2).coerceAtLeast(1)
                val to = (lineNum + 2).coerceAtMost(lines.size)
                val snippet = (from..to).joinToString("\n") { n ->
                    val mark = if (n == lineNum) ">>" else "  "
                    "$mark $n | ${lines[n - 1]}"
                }
                return "$trimmed\n\n$snippet".take(1000)
            }
        }
        return trimmed.take(800)
    }
}
