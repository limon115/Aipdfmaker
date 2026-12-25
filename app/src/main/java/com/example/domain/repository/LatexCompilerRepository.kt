package com.example.domain.repository

import android.content.Context
import android.os.Environment
import com.example.data.datastore.AiSettingsDataStore
import com.example.domain.models.PdfEngine
import com.example.domain.services.pdf.TermuxXeLaTeXBridge
import com.example.domain.services.pdf.TypstDocumentBuilder
import com.example.domain.services.pdf.TypstEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import com.example.data.database.ProjectEntity
import timber.log.Timber
import java.io.FileOutputStream

class LatexCompilerRepository(private val context: Context) {

    fun buildFullLatex(project: ProjectEntity, latexContent: String): String {
        if (latexContent.contains("\\documentclass")) {
            return latexContent
        }
        val subjectName = project.course.ifBlank { "Subject" }
        val chapterName = project.chapter.ifBlank { "Chapter" }
        val detailsText = project.description.ifBlank { "Comprehensive Study Notes" }
        
        return """
        \documentclass[11pt,a4paper]{article}
        \usepackage[a4paper, margin=0.75in]{geometry}
        \usepackage{xcolor}
        \usepackage{amsmath}
        \usepackage{amsfonts}
        \usepackage{amssymb}
        \usepackage{fontspec}
        \usepackage{polyglossia}
        \setmainlanguage{bengali}
        \setotherlanguage{english}
        \usepackage{tikz}
        \usepackage{pgfplots}
        \pgfplotsset{compat=1.18}
        \usepackage{circuitikz}
        \usepackage{booktabs}
        \usepackage{tcolorbox}
        \newenvironment{rectbox}{\begin{tcolorbox}}{\end{tcolorbox}}
        \setmainfont[
            Path=/data/data/com.termux/files/home/,
            Script=Bengali,
            AutoFakeBold=1.5,
            AutoFakeSlant=0.2
        ]{solaiman.ttf}
        \newfontfamily\englishfont{DejaVu Serif}
        \newfontfamily\bengalifont[
            Path=/data/data/com.termux/files/home/,
            Script=Bengali,
            AutoFakeBold=1.5,
            AutoFakeSlant=0.2
        ]{solaiman.ttf}
        % --- Signature Design Color ---
        \definecolor{titlepagecolor}{cmyk}{1,.60,0,.40}
        % --- Professional Serif Typography (Palatino) ---
        \DeclareFixedFont{\subjectfont}{T1}{ppl}{b}{it}{0.5in}
        \DeclareFixedFont{\chapterfont}{T1}{ppl}{b}{n}{0.35in}
        \makeatletter                       
        \def\printauthor{%                  
            {\large \@author}}              
        \makeatother
        % --- Author Information ---
        \author{%
            \textenglish{Khalid Hasan Limon} \\[0.5em]
            \textenglish{HSC 26} \\[0.5em]
            \texttt{\textenglish{Study Notes}}
        }
        % --- Graphical Decoration ---
        \newcommand\titlepagedecoration{%
        \begin{tikzpicture}[remember picture,overlay,shorten >= -10pt]
        \coordinate (aux1) at ([yshift=-15pt]current page.north east);
        \coordinate (aux2) at ([yshift=-410pt]current page.north east);
        \coordinate (aux3) at ([xshift=-4.5cm]current page.north east);
        \coordinate (aux4) at ([yshift=-150pt]current page.north east);
        \begin{scope}[titlepagecolor!40,line width=12pt,rounded corners=12pt]
        \draw
          (aux1) -- coordinate (a)
          ++(225:5) --
          ++(-45:5.1) coordinate (b);
        \draw[shorten <= -10pt]
          (aux3) --
          (a) --
          (aux1);
        \draw[opacity=0.6,titlepagecolor,shorten <= -10pt]
          (b) --
          ++(225:2.2) --
          ++(-45:2.2);
        \end{scope}
        \draw[titlepagecolor,line width=8pt,rounded corners=8pt,shorten <= -10pt]
          (aux4) --
          ++(225:0.8) --
          ++(-45:0.8);
        \begin{scope}[titlepagecolor!70,line width=6pt,rounded corners=8pt]
        \draw[shorten <= -10pt]
          (aux2) --
          ++(225:3) coordinate[pos=0.45] (c) --
          ++(-45:3.1);
        \draw
          (aux2) --
          (c) --
          ++(135:2.5) --
          ++(45:2.5) --
          ++(-45:2.5) coordinate[pos=0.3] (d);   
        \draw 
          (d) -- +(45:1);
        \end{scope}
        \end{tikzpicture}%
        }
        
        \begin{document}
        \XeTeXinterchartokenstate=1
        \begin{titlepage}
        \noindent
        \subjectfont ${subjectName}\par
        \vspace{0.8cm}
        \noindent
        \chapterfont ${chapterName}\par
        \vspace{1.2cm}
        \noindent
        \Large \textit{${detailsText}}
        
        \null\vfill
        \vspace*{1cm}
        \noindent
        \hfill
        \begin{minipage}{0.4\linewidth}
            \begin{flushright}
                \printauthor
            \end{flushright}
        \end{minipage}
        %
        \begin{minipage}{0.02\linewidth}
            \rule{1pt}{125pt}
        \end{minipage}
        \titlepagedecoration
        \end{titlepage}
        
        ${latexContent}
        \end{document}
        """.trimIndent()
    }

    private fun looksLikeTypst(content: String): Boolean {
        if (content.contains("\\documentclass") || content.contains("\\begin{document}")) return false
        return content.contains("#defbox(") ||
            content.contains("#formula(") ||
            content.contains("#example(") ||
            content.contains("#examtip(") ||
            content.contains("#set page(") ||
            content.contains("#set text(")
    }

    fun writeTypstFile(project: ProjectEntity, typstContent: String): File {
        val safeName = com.example.utils.FileUtils.getSafeFileName(project.title, "Project")
        val baseDir = com.example.utils.FileUtils.getExportDirectory(context, "aipdfs/$safeName")
        if (!baseDir.exists() && !baseDir.mkdirs()) {
            Timber.w("Could not make directory: ${baseDir.absolutePath}")
        }
        val fullTypst = if (typstContent.contains("#set page(")) {
            typstContent
        } else {
            TypstDocumentBuilder.buildDocument(
                projectName = project.title.ifBlank { project.chapter.ifBlank { "Study Notes" } },
                bodyContent = typstContent
            )
        }
        val typFile = File(baseDir, "main.typ")
        typFile.writeText(fullTypst, Charsets.UTF_8)
        return typFile
    }

    fun writeTexFile(project: ProjectEntity, latexContent: String): File {
        if (looksLikeTypst(latexContent)) {
            return writeTypstFile(project, latexContent)
        }
        val safeName = com.example.utils.FileUtils.getSafeFileName(project.title, "Project")
        val baseDir = com.example.utils.FileUtils.getExportDirectory(context, "aipdfs/$safeName")
        if (!baseDir.exists() && !baseDir.mkdirs()) {
            Timber.w("Could not make directory: ${baseDir.absolutePath}")
        }
        val fullLatex = buildFullLatex(project, latexContent)
        val texFile = File(baseDir, "main.tex")
        var fileOutputStream: FileOutputStream? = null
        try {
            fileOutputStream = FileOutputStream(texFile)
            fileOutputStream.write(fullLatex.toByteArray(Charsets.UTF_8))
            fileOutputStream.flush()
        } finally {
            fileOutputStream?.close()
        }
        return texFile
    }

    suspend fun compileAndExportPdf(
        onProgress: (Float) -> Unit = {},
        project: ProjectEntity,
        latexContent: String,
        fixScript: String? = null,
        previousPdf: File? = null
    ): Result<Pair<File, File>> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = com.example.utils.FileUtils.getSafeFileName(project.title, "Project")
            val baseDir = com.example.utils.FileUtils.getExportDirectory(context, "aipdfs/$safeName")

            if (!baseDir.exists() && !baseDir.mkdirs()) {
                throw Exception(
                    "Unable to create compilation directory: ${baseDir.absolutePath}"
                )
            }

            val selectedEngine = AiSettingsDataStore(context).aiSettingsFlow.first().pdfEngine
            val useTypst = selectedEngine == PdfEngine.TYPST || looksLikeTypst(latexContent)

            if (useTypst) {
                onProgress(0.2f)
                val typFile = writeTypstFile(project, latexContent)
                onProgress(0.4f)
                Timber.i("Typst file written to: ${typFile.absolutePath}")

                onProgress(0.6f)
                val compileRes = TypstEngine.compile(
                    context = context,
                    typFile = typFile,
                    outputPdf = File(baseDir, "main.pdf")
                ).getOrElse { error ->
                    throw Exception(
                        "Typst compilation failed: ${error.message}",
                        error
                    )
                }

                onProgress(0.85f)
                com.example.utils.FileUtils.replacePreviousCompiledPdf(
                    context = context,
                    projectTitle = project.title,
                    newPdf = compileRes.pdfFile,
                    newTex = typFile,
                    previousPdf = previousPdf
                )

                onProgress(1.0f)
                Pair(compileRes.pdfFile, typFile)
            } else {
                onProgress(0.2f)
                val texFile = writeTexFile(project, latexContent)
                onProgress(0.4f)
                Timber.i("LaTeX file written to: ${texFile.absolutePath}")

                onProgress(0.6f)
                val result = TermuxXeLaTeXBridge.compile(
                    context = context,
                    texFile = texFile,
                    fixScript = fixScript
                ).getOrElse { error ->
                    throw Exception(
                        "XeLaTeX compilation failed: ${error.message}",
                        error
                    )
                }

                onProgress(0.85f)
                // Replace previous PDF and any legacy/cached variants with the recompiled output
                com.example.utils.FileUtils.replacePreviousCompiledPdf(
                    context = context,
                    projectTitle = project.title,
                    newPdf = result,
                    newTex = texFile,
                    previousPdf = previousPdf
                )

                onProgress(1.0f)
                Pair(result, texFile)
            }
        }
    }

    fun getCompiledPdf(project: ProjectEntity): File? {
        return com.example.utils.FileUtils.findCompiledPdf(context, project.title, project.lastUpdated)
    }
}
