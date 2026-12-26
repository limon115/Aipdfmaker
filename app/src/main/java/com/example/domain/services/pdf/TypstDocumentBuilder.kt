package com.example.domain.services.pdf

object TypstDocumentBuilder {

    fun escapeString(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .trim()
    }

    fun sanitizeFragment(raw: String): String {
        var text = raw.trim()
        val fenced = Regex("```(?:typst|typ)?\\s*\\n([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
        val match = fenced.find(text)
        if (match != null) {
            text = match.groupValues[1].trim()
        } else {
            text = text
                .removePrefix("```typst")
                .removePrefix("```typ")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        }

        // Strip stray document-level rules if the AI emitted them
        text = text
            .replace(Regex("""(?m)^#set\s+page\([^\n]*\)\s*$"""), "")
            .replace(Regex("""(?m)^#set\s+text\([^\n]*\)\s*$"""), "")
            .replace("\u00A0", " ")
            .replace("```", "")
            .trim()

        // Fix common LaTeX commands leaked into Typst math/text
        val latexFixes = listOf(
            Regex("""\\bar\(([^()\n}]+)\}""") to "overline($1)",
            Regex("""\\bar\{([^}\n]+)\}""") to "overline($1)",
            Regex("""\\hat\(([^()\n}]+)\}""") to "hat($1)",
            Regex("""\\hat\{([^}\n]+)\}""") to "hat($1)",
            Regex("""\\vec\(([^()\n}]+)\}""") to "arrow($1)",
            Regex("""\\vec\{([^}\n]+)\}""") to "arrow($1)",
            Regex("""\\sqrt\(([^()\n}]+)\}""") to "sqrt($1)",
            Regex("""\\sqrt\{([^}\n]+)\}""") to "sqrt($1)",
            Regex("""\\text\{([^}\n]+)\}""") to "\"$1\"",
            Regex("""\\frac\{([^}\n]+)\}\{([^}\n]+)\}""") to "($1) / ($2)"
        )
        for ((pattern, replacement) in latexFixes) {
            text = text.replace(pattern, replacement)
        }
        text = text
            .replace("\\times", "times")
            .replace("\\cdot", "dot.c")
            .replace("\\pm", "plus.minus")
            .replace("\\neq", "!=")
            .replace("\\leq", "<=")
            .replace("\\geq", ">=")
            .replace("\\approx", "approx")
            .replace("\\infty", "oo")
            .replace("\\Omega", "Omega")
            .replace("\\omega", "omega")
            .replace("\\sigma", "sigma")
            .replace("\\mu", "mu")
            .replace("\\Delta", "Delta")
            .replace("\\pi", "pi")
            .replace("\\theta", "theta")

        // Convert Markdown **bold** to Typst *bold*
        text = text.replace(Regex("""\*\*([^*\n]+?)\*\*"""), "*$1*")

        // Fix LaTeX \emptyset and bare "empty" inside $...$ math mode -> Typst emptyset
        text = text.replace("\\emptyset", "emptyset")
        text = Regex("""\$([^$]+)\$""").replace(text) { m ->
            val inner = m.groupValues[1].replace(Regex("""\bempty\b"""), "emptyset")
            "$$inner$"
        }

        // Wrap pure ASCII-art branch lines (e.g., "/" and "\") in raw text blocks
        val asciiBranchRegex = Regex("""^[\s/\\|_\-+^v]+$""")
        val rawLines = text.lines()
        val rebuilt = mutableListOf<String>()
        var inAscii = false
        for (line in rawLines) {
            val isAsciiTree = (line.contains("/") && line.contains("\\")) && asciiBranchRegex.matches(line)
            if (isAsciiTree && !inAscii) {
                rebuilt.add("```text")
                inAscii = true
            } else if (!isAsciiTree && inAscii) {
                rebuilt.add("```")
                inAscii = false
            }
            rebuilt.add(line)
        }
        if (inAscii) rebuilt.add("```")

        return rebuilt.joinToString("\n")
    }

    fun buildDocument(projectName: String, bodyContent: String, primaryFont: String = ""): String {
        val defaultFonts = listOf("Noto Serif Bengali", "Hind Siliguri", "Kalpurush", "Noto Sans Bengali", "Baskervville")
        val fontStack = if (primaryFont.isNotBlank()) {
            (listOf(primaryFont.trim()) + defaultFonts).distinct()
        } else {
            defaultFonts
        }
        val fontTuple = fontStack.joinToString(", ") { "\"${escapeString(it)}\"" }
        val safeTitle = escapeString(projectName.ifBlank { "Study Notes" })
        val cleanBody = sanitizeFragment(bodyContent)

        return """
#let primary = rgb("#1E3A5F")
#let accent = rgb("#4F46E5")
#let teal = rgb("#0F766E")
#let amber = rgb("#B45309")
#let softBlue = rgb("#F0F4F8")
#let softIndigo = rgb("#EEF2FF")
#let softTeal = rgb("#F0FDFA")
#let softAmber = rgb("#FFFBEB")
#let borderGray = rgb("#CBD5E1")

#set document(title: "$safeTitle", author: "AiPdfMaker Notes")
#set page(
  paper: "a4",
  margin: (top: 1.9cm, bottom: 2.0cm, left: 1.7cm, right: 1.7cm),
  header: [
    #set text(size: 8.5pt, fill: rgb("#64748B"))
    #grid(
      columns: (1fr, auto),
      [#text(fill: primary, weight: "bold")[AiPdfMaker Notes]],
      [$safeTitle]
    )
    #v(-4pt)
    #line(length: 100%, stroke: 0.4pt + borderGray)
  ],
  footer: context [
    #set text(size: 8.5pt, fill: rgb("#64748B"))
    #align(center)[#counter(page).display()]
  ]
)

#set text(
  font: ($fontTuple),
  size: 11pt,
  lang: "bn",
  fill: rgb("#0F172A")
)
#set par(leading: 0.78em, spacing: 0.9em, justify: false)
#set heading(numbering: "1.1")

#show heading.where(level: 1): it => block(above: 1.4em, below: 0.7em, breakable: false)[
  #text(size: 15pt, weight: "bold", fill: primary)[#it]
  #v(-4pt)
  #line(length: 100%, stroke: 1.2pt + accent)
]
#show heading.where(level: 2): it => block(above: 1.1em, below: 0.5em, breakable: false)[
  #text(size: 12.5pt, weight: "bold", fill: teal)[#it]
]
#show heading.where(level: 3): it => block(above: 0.9em, below: 0.4em, breakable: false)[
  #text(size: 11pt, weight: "bold", fill: primary)[#it]
]

#let callout(bg, frame, title: none, body) = block(
  width: 100%,
  fill: bg,
  stroke: (left: 3pt + frame, rest: 0.6pt + frame.lighten(40%)),
  radius: 4pt,
  inset: (x: 11pt, y: 9pt),
  above: 0.8em,
  below: 0.8em,
  breakable: true,
)[
  #if title != none [
    #text(weight: "bold", fill: frame)[#title]
    #v(4pt)
  ]
  #body
]

#let formula(title: "Formula", body) = callout(softIndigo, accent, title: title, body)
#let example(title: "Worked Example", body) = callout(softTeal, teal, title: title, body)
#let examtip(title: "Exam Tip", body) = callout(softAmber, amber, title: title, body)
#let defbox(title: "Definition", body) = callout(softBlue, primary, title: title, body)

// Cover Header
#block(
  width: 100%,
  fill: primary,
  radius: 6pt,
  inset: (x: 18pt, y: 16pt),
  below: 14pt
)[
  #text(size: 18pt, weight: "bold", fill: white)[$safeTitle]
  #v(4pt)
  #grid(
    columns: (1fr, auto),
    [#text(size: 9.5pt, fill: rgb("#E2E8F0"))[Structured Study Notes]],
    [#text(size: 9.5pt, fill: rgb("#E2E8F0"))[#datetime.today().display()]]
  )
]

#outline(title: [সূচিপত্র], indent: 1.5em)
#pagebreak()

$cleanBody
        """.trimIndent()
    }
}
