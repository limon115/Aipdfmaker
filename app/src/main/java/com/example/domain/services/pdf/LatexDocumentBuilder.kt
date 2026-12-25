package com.example.domain.services.pdf

object LatexDocumentBuilder {

    fun escapeTitle(title: String): String {
        return title
            .replace("\\", "\\textbackslash{}")
            .replace("&", "\\&")
            .replace("%", "\\%")
            .replace("$", "\\$")
            .replace("#", "\\#")
            .replace("_", "\\_")
            .replace("{", "\\{")
            .replace("}", "\\}")
            .replace("~", "\\textasciitilde{}")
            .replace("^", "\\textasciicircum{}")
            .trim()
    }

    /**
     * Cleans raw AI-generated LaTeX fragments so they embed cleanly inside
     * the shared textbook preamble without wrapper or syntax collisions.
     */
    fun sanitizeFragment(raw: String): String {
        var text = raw.trim()

        // Strip markdown code fences (including prose before/after fences)
        val fenced = Regex("```(?:latex|tex)?\\s*\\n([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
        val match = fenced.find(text)
        if (match != null) {
            text = match.groupValues[1].trim()
        } else {
            text = text
                .removePrefix("```latex")
                .removePrefix("```tex")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        }

        // Strip stray full-document wrappers if AI ignored fragment instructions
        if (text.contains("\\begin{document}") && text.contains("\\end{document}")) {
            val start = text.indexOf("\\begin{document}") + "\\begin{document}".length
            val end = text.lastIndexOf("\\end{document}")
            if (start < end) {
                text = text.substring(start, end).trim()
            }
        }
        text = text
            .replace(Regex("""\\documentclass(\[[^\]]*\])?\{[^}]*\}"""), "")
            .replace(Regex("""\\usepackage(\[[^\]]*\])?\{[^}]*\}"""), "")
            .replace("\\maketitle", "")
            .replace("\\tableofcontents", "")
            .trim()

        // Normalize common AI Unicode math / markdown leaks
        text = text
            .replace("\u00A0", " ")
            .replace(Regex("""\*\*([^*\n]+)\*\*"""), """\textbf{$1}""")
            .replace("```", "")

        // Replace unsupported Unicode arrows/symbols outside commands when common
        text = text
            .replace("≤", "\\ensuremath{\\le}")
            .replace("≥", "\\ensuremath{\\ge}")
            .replace("≠", "\\ensuremath{\\ne}")
            .replace("≈", "\\ensuremath{\\approx}")
            .replace("→", "\\ensuremath{\\to}")
            .replace("⇒", "\\ensuremath{\\Rightarrow}")
            .replace("×", "\\ensuremath{\\times}")
            .replace("÷", "\\ensuremath{\\div}")
            .replace("±", "\\ensuremath{\\pm}")
            .replace("∞", "\\ensuremath{\\infty}")

        // Fix math-only Greek/symbol macros trapped inside \text{...} (prevents Missing $ inserted)
        text = text.replace(
            Regex("""\\text\{\s*(\\(?:Omega|mu|pi|theta|alpha|beta|gamma|Delta|Sigma|lambda|sigma|rho|phi|omega))\s*\}"""),
            "$1"
        )

        // Unwrap math mode inside \textenglish{$...$} -> $...$ (prevents polyglossia/math switching bugs)
        text = text.replace(
            Regex("""\\textenglish\{\s*(\$[^$]+\$)\s*\}"""),
            "$1"
        )

        // Remove invalid 'circle' style key inside TikZ \draw[...] options
        text = text.replace(
            Regex("""(\\draw\[[^\]]*),\s*circle\s*([,\]])"""),
            "$1$2"
        )
        text = text.replace(
            Regex("""(\\draw\[)\s*circle\s*,\s*"""),
            "$1"
        )

        // Wrap unbraced title=\textbf{...} inside tcolorbox [...] options
        text = text.replace(
            Regex("""title=\\textbf\{([^}]*)\}(?=[,\]])"""),
            "title={\\textbf{$1}}"
        )

        // Fix invalid xcolor typo like colback=blue!5frame -> colback=blue!5
        text = text.replace(
            Regex("""(colback|colframe)=([a-zA-Z]+!\d+)frame\b"""),
            "$1=$2"
        )

        // Restore missing backslash on bare textbf{...} / textit{...}
        text = text.replace(
            Regex("""(?<!\\)\b(textbf|textit|textenglish)\{"""),
            "\\$1{"
        )

        // Fix missing \end{...} for the most frequent environments
        val trackedEnvs = listOf("tcolorbox", "rectbox", "formulaBox", "exampleBox", "tipBox", "definitionBox", "itemize", "enumerate", "align*", "align", "equation*", "equation", "tabular", "tikzpicture")
        for (env in trackedEnvs) {
            val escaped = Regex.escape(env)
            val opens = Regex("""\\begin\{$escaped\}""").findAll(text).count()
            val closes = Regex("""\\end\{$escaped\}""").findAll(text).count()
            if (opens > closes) {
                text += "\n" + "\\end{$env}\n".repeat(opens - closes)
            }
        }

        return text.trim()
    }

    fun buildDocument(projectName: String, bodyContent: String): String {
        val safeTitle = escapeTitle(projectName.ifBlank { "Study Notes" })
        val cleanBody = sanitizeFragment(bodyContent)

        return """
\documentclass[11pt,a4paper]{article}

% Layout & Typography
\usepackage[a4paper, top=0.75in, bottom=0.8in, left=0.7in, right=0.7in, headheight=14pt]{geometry}
\usepackage{setspace}
\setstretch{1.22}
\setlength{\parindent}{0pt}
\setlength{\parskip}{5pt}
\sloppy
\emergencystretch=3em

% Math & Science
\usepackage{amsmath, amssymb, amsfonts, mathtools, amsthm}
\usepackage[version=4]{mhchem}
\usepackage{chemfig}
\usepackage{siunitx}

% Tables, Lists & Floats
\usepackage{booktabs}
\usepackage{array}
\usepackage{tabularx}
\usepackage{longtable}
\usepackage{enumitem}
\setlist{itemsep=3pt, topsep=4pt}
\usepackage{float}
\usepackage{multicol}
\usepackage{caption}

% Graphics & Diagrams
\usepackage{xcolor}
\usepackage{tikz}
\usepackage{pgfplots}
\pgfplotsset{compat=1.18}
\usepackage{circuitikz}

% Academic Color Palette
\definecolor{PrimaryBlue}{HTML}{1E3A5F}
\definecolor{AccentIndigo}{HTML}{4F46E5}
\definecolor{TealBox}{HTML}{0F766E}
\definecolor{AmberBox}{HTML}{B45309}
\definecolor{SoftBlueBg}{HTML}{F0F4F8}
\definecolor{SoftTealBg}{HTML}{F0FDFA}
\definecolor{SoftAmberBg}{HTML}{FFFBEB}
\definecolor{SoftIndigoBg}{HTML}{EEF2FF}
\definecolor{BorderGray}{HTML}{CBD5E1}
\definecolor{severe}{HTML}{DC2626}
\definecolor{cobalt}{HTML}{1D4ED8}
\definecolor{emerald}{HTML}{059669}
\definecolor{crimson}{HTML}{B91C1C}
\definecolor{navy}{HTML}{1E3A5F}
\definecolor{slate}{HTML}{475569}

% Fonts & Bengali Support (Termux XeLaTeX)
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
\newfontfamily\bengalifont[
    Path=/data/data/com.termux/files/home/,
    Script=Bengali,
    AutoFakeBold=1.5,
    AutoFakeSlant=0.2
]{solaiman.ttf}

% Styled Section Headings
\usepackage{titlesec}
\titleformat{\section}
    {\Large\bfseries\color{PrimaryBlue}}
    {\thesection.}{0.6em}{}
    [\vspace{2pt}{\color{AccentIndigo}\titlerule[1pt]}]
\titleformat{\subsection}
    {\large\bfseries\color{TealBox}}
    {\thesubsection}{0.5em}{}
\titleformat{\subsubsection}
    {\normalsize\bfseries\color{PrimaryBlue}}
    {\thesubsubsection}{0.4em}{}

% Running Headers & Footers
\usepackage{fancyhdr}
\pagestyle{fancy}
\fancyhf{}
\fancyhead[L]{\small\color{PrimaryBlue}\textenglish{AiPdfMaker Notes}}
\fancyhead[R]{\small\color{gray}$safeTitle}
\fancyfoot[C]{\small\color{gray}\thepage}
\renewcommand{\headrulewidth}{0.4pt}
\renewcommand{\headrule}{\hbox to\headwidth{\color{BorderGray}\leaders\hrule height \headrulewidth\hfill}}

% Breakable Callout Boxes (safe with optional args)
\usepackage[most]{tcolorbox}
\tcbset{
    enhanced,
    breakable,
    boxrule=0.8pt,
    arc=3pt,
    left=8pt,
    right=8pt,
    top=6pt,
    bottom=6pt,
    fonttitle=\bfseries
}
\newtcolorbox{rectbox}[1][]{
    colback=SoftBlueBg,
    colframe=PrimaryBlue,
    #1
}
\newtcolorbox{formulaBox}[1][]{
    colback=SoftIndigoBg,
    colframe=AccentIndigo,
    #1
}
\newtcolorbox{exampleBox}[1][]{
    colback=SoftTealBg,
    colframe=TealBox,
    #1
}
\newtcolorbox{tipBox}[1][]{
    colback=SoftAmberBg,
    colframe=AmberBox,
    #1
}
\newtcolorbox{definitionBox}[1][]{
    colback=SoftBlueBg,
    colframe=PrimaryBlue,
    #1
}

% Hyperref loaded LAST
\usepackage[colorlinks=true, linkcolor=PrimaryBlue, urlcolor=AccentIndigo, citecolor=TealBox]{hyperref}

\begin{document}

% Clean Cover / Title Header
\begin{tcolorbox}[
    colback=PrimaryBlue,
    colframe=PrimaryBlue,
    coltext=white,
    arc=4pt,
    top=16pt,
    bottom=16pt,
    left=16pt,
    right=16pt,
    breakable=false
]
    {\LARGE\bfseries $safeTitle}\\[6pt]
    {\small\textenglish{Structured Study Notes}} \hfill {\small \today}
\end{tcolorbox}

\tableofcontents
\vspace{8pt}
{\color{BorderGray}\hrule}
\newpage

$cleanBody

\end{document}
        """.trimIndent()
    }
}
