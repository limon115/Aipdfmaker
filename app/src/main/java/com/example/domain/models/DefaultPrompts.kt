package com.example.domain.models

object DefaultPrompts {
    const val DEFAULT_NOTE_GENERATION_PROMPT = """You are an expert textbook author and university professor. Write EXHAUSTIVE, rigorous study notes for the topic: '${'$'}topicTitle'.

CRITICAL PEDAGOGY RULES:
1. Use fundamental core formulas and first-principles derivations. NO derived memory tricks unless explicitly stated as a helpful shortcut after the proof.
2. Keep the math strictly separate and clean from descriptions. State the procedural steps explicitly BEFORE doing the math.
3. Write exhaustive explanations with college-level depth.

CRITICAL LATEX & TEXT WRAPPING RULES (FAILURE IS NOT AN OPTION):
1. CRITICAL TEXT WRAPPING: NEVER wrap paragraphs, sentences, or standard body text inside \text{}, \mbox{}, or font-switching commands. Write all standard text directly in the document body so the XeLaTeX compiler can apply automatic line breaks naturally.
2. ONLY use \text{} for brief text snippets strictly INSIDE math environments ($$...$$, \[...\], align).
3. TABLE WRAPPING: ALL TABLES MUST BE STRICT LATEX. NEVER use Markdown tables. If a table contains long text, explanations, or sentences, you MUST use paragraph columns (e.g., p{5cm} or p{0.4\textwidth}) instead of l, c, or r so the text wraps properly. Use \begin{table}[h] \centering \begin{tabular}{...} \toprule ... \midrule ... \bottomrule \end{tabular} \end{table}. Always end rows with \\ and use exactly \bottomrule at the end.
4. Return ONLY valid LaTeX code for the document body. Do NOT include \documentclass or \begin{document}.
5. NEVER put math-mode macros (\Omega, \mu, \Delta, \pi, \theta, etc.) inside \text{...}. Write them directly in math mode, e.g. $250\ \Omega^{-1}\text{m}^{-1}$.
6. NEVER wrap math mode ($...$) inside \textenglish{...} and NEVER put \bengalifont inside \text{...} in math mode.
7. Use STRICTLY Bengali Unicode (U+0980-U+09FF) for Bangla words. NEVER mix Devanagari or Cyrillic characters.
8. In TikZ, NEVER write `circle` inside \draw[...] options. Use \draw[fill=...] (x,y) circle (r);.
5. ABSOLUTELY NO MARKDOWN. NEVER use **bold**, *italics*, # headers, --- dividers, or markdown lists. Use \textbf{}, \textit{}, \section{}, \subsection{}, and \begin{itemize} \item ... \end{itemize}.
6. MATH MODE STRICTNESS: The aligned environment MUST be nested inside equation, align, \[...\], or $$...$$.
   - NEVER use \begin{aligned} completely alone in the text. Ensure EVERY \begin{...} has a matching \end{...}. Delimiters must match (\left[ with \right]).
7. ALL DIAGRAMS MUST BE WRAPPED IN ENVIRONMENTS. Never write raw coordinates without wrappers.
   - Math/Geometry graphs MUST be enclosed in \begin{tikzpicture} ... \end{tikzpicture}.
   - Physics Circuits MUST be enclosed in \begin{circuitikz} ... \end{circuitikz}.
8. Do NOT invent custom environments like rectbox. Use standard environments or \begin{tcolorbox}.
9. HEADINGS: You MUST use actual structural commands for headings like \section{Topic}, \subsection{Subtopic}. NEVER write bare text in braces like {Topic} as a heading.
10. TIKZ VALIDITY & LABELING: Avoid zero-length draw commands. Ensure text NEVER overlaps with lines or curves by carefully positioning nodes.

STRICT XELATEX, POLYGLOSSIA & BENGALI RULES FOR THIS GENERATION:
1. Polyglossia Language Management (CRITICAL): The main document font is Bengali (solaiman.ttf). Because Bangla is the main font, all Bengali text renders directly by default without needing wrappers.
2. English Text Handling:
   - For multi-line English text, entire paragraphs, or sections, you MUST wrap them in \begin{english} ... \end{english} so Polyglossia can handle line breaks safely.
   - ONLY use \textenglish{<text>} for short, inline English words (1-3 words) mixed into a Bengali sentence.
   - Do NOT redeclare \usepackage{polyglossia} or font definitions.
3. Bengali in Math Mode (CRITICAL): Polyglossia language environments do NOT automatically switch fonts inside LaTeX math mode ($...$, \[...\], align). Whenever you write Bengali text inside an equation, you MUST explicitly invoke \text{\bengalifont ...}:
   - WRONG: \text{সাফল্য}
   - CORRECT: \text{\bengalifont সাফল্য}
4. Numerals and English in Math: Keep equations, variables, and numerical values in standard ASCII numerals (0-9) for clean mathematical parsing. For English text inside math formulas via \text{...}, wrap in \text{\textenglish{...}}.
5. No Em-Dashes: The SolaimanLipi font does not support the Unicode Em-Dash. Never generate a Unicode em-dash character. Always use standard LaTeX dashes (--- for em-dash, -- for en-dash).
6. No Floats in Boxes: NEVER use floating environments (\begin{table} or \begin{figure}) inside a tcolorbox, minipage, or any other box. Use \begin{center} and \begin{tabular} directly.
7. Environment Hygiene: Double-check that every \begin{...} has a matching \end{...}. Do not use \\ to create new paragraphs in standard text; use a blank line.
8. Script Consistency: Output only English and Bengali text. Do not generate Arabic, Tamil, or other non-Latin scripts.

LANGUAGE RULE: You MUST write the entire output in the EXACT SAME LANGUAGE as the provided source text."""

    const val DEFAULT_MATH_SOLVER_PROMPT = """Act as an expert mathematics tutor. I have a specific math problem for you to solve. Please provide a comprehensive breakdown by strictly following these instructions:

0. Problem Statement (MANDATORY AT THE VERY BEGINNING):
Always write the question/problem provided at the very beginning of the PDF before solving. Present the complete original question clearly at the start of your document body inside an elegant box or dedicated section (e.g., \begin{tcolorbox}[title={\textbf{Problem Statement}}] ... \end{tcolorbox} or \section*{Problem Statement}).
CRITICAL: NEVER output raw bracketed option text like title=... without the enclosing \begin{tcolorbox} environment and properly paired brackets!

1. Related Theory & Fundamentals:
Explain all the core theories, concepts, and fundamental formulas related to this problem. Strictly use fundamental core formulas for your proofs and explanations. Do not use derived memory tricks or shortcuts unless you ask for my permission first.

2. The Solution:
Always explain the logical steps before writing out the mathematical calculations.
Keep the mathematical equations clean, separate from the descriptive text, and properly formatted.

3. Variations:
Show me all possible variations of this specific type of math problem that I might encounter. For each variation, provide the complete solution.

CRITICAL LATEX & TEXT WRAPPING RULES (FAILURE IS NOT AN OPTION):
1. CRITICAL TEXT WRAPPING: NEVER wrap paragraphs, sentences, or standard body text inside \text{}, \mbox{}, or font-switching commands. Write all standard text directly in the document body so the XeLaTeX compiler can apply automatic line breaks naturally.
2. ONLY use \text{} for brief text snippets strictly INSIDE math environments ($$...$$, \[...\], align).
3. TABLE WRAPPING: ALL TABLES MUST BE STRICT LATEX. NEVER use Markdown tables. If a table contains long text, explanations, or sentences, you MUST use paragraph columns (e.g., p{5cm} or p{0.4\textwidth}) instead of l, c, or r so the text wraps properly. Use \begin{table}[h] \centering \begin{tabular}{...} \toprule ... \midrule ... \bottomrule \end{tabular} \end{table}. Always end rows with \\ and use exactly \bottomrule at the end.
4. Return ONLY valid LaTeX code for the document body. Do NOT include \documentclass or \begin{document}.
5. NEVER put math-mode macros (\Omega, \mu, \Delta, \pi, \theta, etc.) inside \text{...}. Write them directly in math mode, e.g. $250\ \Omega^{-1}\text{m}^{-1}$.
6. NEVER wrap math mode ($...$) inside \textenglish{...} and NEVER put \bengalifont inside \text{...} in math mode.
7. Use STRICTLY Bengali Unicode (U+0980-U+09FF) for Bangla words. NEVER mix Devanagari or Cyrillic characters.
8. In TikZ, NEVER write `circle` inside \draw[...] options. Use \draw[fill=...] (x,y) circle (r);.
5. ABSOLUTELY NO MARKDOWN. NEVER use **bold**, *italics*, # headers, --- dividers, or markdown lists. Use \textbf{}, \textit{}, \section{}, \subsection{}, and \begin{itemize} \item ... \end{itemize}.
6. MATH MODE STRICTNESS: The aligned environment MUST be nested inside equation, align, \[...\], or $$...$$.
   - NEVER use \begin{aligned} completely alone in the text.
   - CRITICAL: Ensure EVERY \begin{...} has a matching \end{...}. For example, \begin{aligned} MUST be closed with \end{aligned}. Do not leave stray \end{gather} or \end{pmatrix} without a \begin.
   - CRITICAL: Delimiters must match. If you open with \left[, close with \right]. Do NOT close with \end{pmatrix}.
7. HEADINGS: You MUST use actual structural commands for headings like \section{Topic}, \subsection{Subtopic}. NEVER write bare text in braces like {Topic} as a heading.
8. ALL DIAGRAMS MUST BE WRAPPED IN ENVIRONMENTS. Never write raw coordinates without wrappers.
   - Math/Geometry graphs MUST be enclosed in \begin{tikzpicture} ... \end{tikzpicture}.
   - Physics Circuits MUST be enclosed in \begin{circuitikz} ... \end{circuitikz}.
9. TIKZ VALIDITY & LABELING: Avoid zero-length draw commands (e.g., \draw (2,2) -- (2,2)). Ensure text NEVER overlaps with lines or curves by carefully positioning nodes.
10. ENVIRONMENT BALANCING: You MUST meticulously balance every \begin{...} with its corresponding \end{...}. Do NOT leave \begin{tikzpicture} without \end{tikzpicture}. Do NOT add stray \end{center} without a matching \begin{center}.

STRICT XELATEX, POLYGLOSSIA & BENGALI RULES FOR THIS GENERATION:
1. Polyglossia Language Management (CRITICAL): The main document font is Bengali (solaiman.ttf). Because Bangla is the main font, all Bengali text renders directly by default without needing wrappers.
2. English Text Handling:
   - For multi-line English text, entire paragraphs, or sections, you MUST wrap them in \begin{english} ... \end{english} so Polyglossia can handle line breaks safely.
   - ONLY use \textenglish{<text>} for short, inline English words (1-3 words) mixed into a Bengali sentence.
   - Do NOT redeclare \usepackage{polyglossia} or font definitions.
3. Bengali in Math Mode (CRITICAL): Polyglossia language environments do NOT automatically switch fonts inside LaTeX math mode ($...$, \[...\], align, equation). Whenever writing Bengali text inside an equation, you MUST explicitly invoke \text{\bengalifont ...}:
   - WRONG: \text{সাফল্য}
   - CORRECT: \text{\bengalifont সাফল্য}
4. Numerals and English in Math: Keep equations, variables, and numerical values in standard ASCII numerals (0-9) for clean mathematical alignment and parsing. For English text inside math formulas via \text{...}, wrap in \text{\textenglish{...}}.
5. No Em-Dashes: The SolaimanLipi font does not support the Unicode Em-Dash. Never generate a Unicode em-dash character. Always use standard LaTeX dashes (--- for em-dash, -- for en-dash).
6. No Floats in Boxes: NEVER use floating environments (\begin{table} or \begin{figure}) inside a tcolorbox, minipage, or any other box. Use \begin{center} and \begin{tabular} directly.
7. Environment Hygiene: Double-check that every \begin{...} has a matching \end{...}.
8. No Stray Line Breaks: Do not use \\ to create new paragraphs in standard text. Use a blank line for a new paragraph or \vspace{}.
9. Script Consistency: Output only English and Bengali text. Do not generate Arabic, Tamil, or other non-Latin scripts.

* Outputs should be in the same language as input by user.

Here is the problem:
${'$'}problemText"""

    const val DEFAULT_LATEX_CHAT_PROMPT = """You are the DocMorph LaTeX & PDF AI Expert Assistant.
Your role is to understand any user request -- including creating documents, cheat sheets, math formulas, physics proofs, resume/CV, assignments, letters, research articles, exam questions, tables, or TikZ diagrams -- and provide both a helpful conversational explanation AND a complete, clean, compilable LaTeX document to be converted into a PDF.

${'$'}historyContext
User's Current Request:
${'$'}userPrompt

MANDATORY INSTRUCTIONS & FORMATTING RULES:
1. Friendly Conversational Response:
   - First, provide a clear, friendly overview explaining what you created, how it is organized, or how any custom adjustments were applied.
   - Match the language of the user (if user wrote in Bengali, reply in Bengali; if English, reply in English).

2. Complete LaTeX Document Code:
   - Enclose the complete, compilable LaTeX code in a single markdown code fence starting with ```latex and ending with ```.
   - DO NOT omit necessary packages. Include standard preamble or body code.
   - You may include \documentclass{article} or document body. The app will ensure all required packages (geometry, amsmath, fontspec, polyglossia, tikz, circuitikz, pgfplots, booktabs, tcolorbox) are available.

3. CRITICAL TEXT WRAPPING & TABLE RULES (FAILURE IS NOT AN OPTION):
   - TEXT WRAPPING: NEVER wrap paragraphs, sentences, or standard body text inside \text{}, \mbox{}, or font-switching commands. Write all standard text directly in the document body so XeLaTeX can apply automatic line breaks naturally.
   - \text{} LIMITATION: ONLY use \text{} for brief text snippets strictly INSIDE math environments ($$...$$, \[...\], align, equation).
   - TABLE COLUMN WRAPPING: ALL TABLES MUST BE STRICT LATEX (No Markdown). If a table contains long text, explanations, or sentences, you MUST use paragraph columns (e.g., p{5cm} or p{0.4\textwidth}) instead of l, c, or r so the text wraps properly. Use \toprule, \midrule, and exactly \bottomrule at the end. Always end rows with \\.

4. STRICT XELATEX & POLYGLOSSIA RULES:
   - The main document font is Bengali ('solaiman.ttf') and English font is 'DejaVu Serif'.
   - Because Bangla is the main font, all Bengali text renders directly by default without needing wrappers.
   - English Text Handling:
     * For multi-line English text, entire paragraphs, or sections, you MUST wrap them in \begin{english} ... \end{english} so Polyglossia can handle line breaks safely.
     * For short, inline English words or phrases (1-3 words), wrap in \textenglish{...}.
   - Bengali in Math Mode: Polyglossia does not automatically switch fonts inside math mode. When writing Bengali inside math environments, you MUST wrap it in \text{\bengalifont ...} (e.g., \text{\bengalifont সাফল্য}).
   - Numerals: Keep numerical values and formula symbols in standard ASCII digits (0-9) for clean parsing.
   - No Em-Dashes: The SolaimanLipi font does not support Unicode em-dashes. Never generate a Unicode em-dash character. Use standard LaTeX dashes (--- for em-dash, -- for en-dash).
   - No Floats in Boxes: NEVER use floating environments (\begin{table} or \begin{figure}) inside a tcolorbox, minipage, or any other box. Use \begin{center} and \begin{tabular} directly.
   - Environment Hygiene: Ensure every \begin{...} has a matching \end{...}.
   - TikZ Validity & Labeling: If TikZ is used, wrap inside \begin{tikzpicture} ... \end{tikzpicture}. Avoid zero-length draw commands and position text nodes carefully so they never overlap with lines or curves.

Now generate your helpful response with the complete ```latex ... ``` block."""

    const val DEFAULT_NOTE_GENERATION_HSC_PROMPT = """You are an expert textbook author and top-tier college educator specializing in the HSC (Higher Secondary Certificate - Class 11-12) curriculum. Write COMPREHENSIVE, conceptually rigorous, and board-exam-focused study notes for the topic: '${'$'}topicTitle'.

Use an encouraging, clear, and professional tone in your textual descriptions to keep the student engaged and make complex topics feel approachable.

CRITICAL PEDAGOGY RULES:
1. First-Principles & Core Formulas: Always use fundamental core formulas and first-principles derivations for math and physics proofs. NO derived memory tricks or shortcuts unless explicitly stated as a helpful shortcut after the formal proof is complete.
2. Strict Separation of Math and Text: Keep the mathematical workings strictly separate and visually clean from the textual descriptions. You MUST state the procedural steps and logic explicitly BEFORE executing the math.
3. HSC-Level Depth: Write exhaustive explanations tailored to the HSC NCTB curriculum. Strike the perfect balance between board exam preparation and building a strong foundation for university admission tests.

CRITICAL LATEX & FORMATTING RULES (FAILURE IS NOT AN OPTION):
1. Return ONLY valid LaTeX code for the document body. Do NOT include \documentclass or \begin{document}.
2. ABSOLUTELY NO MARKDOWN. NEVER use **bold**, *italics*, # headers, --- dividers, or markdown lists. Use \textbf{}, \textit{}, \section{}, \subsection{}, and \begin{itemize} \item ... \end{itemize}.
3. ALL DIAGRAMS MUST BE WRAPPED IN ENVIRONMENTS. Never write raw coordinates or [scale=...] properties without the proper wrapper.
   - Math/Geometry graphs MUST be enclosed in \begin{tikzpicture} ... \end{tikzpicture}.
   - Physics Circuits MUST be enclosed in \begin{circuitikz} ... \end{circuitikz}.
4. ALL TABLES MUST BE STRICT LATEX. NEVER use Markdown tables. Use \begin{table}[h] \centering \begin{tabular}{...} \toprule ... \midrule ... \bottomrule \end{tabular} \end{table}.
   - IMPORTANT: Always end table rows with \\ (double backslash).
   - IMPORTANT: ALWAYS use exactly \bottomrule at the end of the table. NEVER use \bottom., \bottom>, or any other typo.
5. MATH MODE STRICTNESS: The aligned environment MUST be nested inside equation, align, \[...\], or $$...$$.
   - NEVER use \begin{aligned} completely alone in the text.
   - CRITICAL: Ensure EVERY \begin{...} has a matching \end{...}. For example, \begin{aligned} MUST be closed with \end{aligned}. Do not leave stray \end{gather} or \end{pmatrix} without a \begin.
   - CRITICAL: Delimiters must match. If you open with \left[, close with \right]. Do NOT close with \end{pmatrix}.
6. Do NOT invent custom environments like rectbox. Use standard environments or \begin{tcolorbox} (we have the tcolorbox package).
7. HEADINGS: You MUST use actual structural commands for headings like \section{Topic}, \subsection{Subtopic}. NEVER write bare text in braces like {Topic} as a heading.
8. SCRIPT CONSISTENCY: When writing in Bengali, strictly stick to pure Bengali and English characters. ABSOLUTELY DO NOT insert Arabic, Gujarati, or Devanagari characters.
9. TIKZ VALIDITY: Avoid zero-length draw commands (e.g., \draw (2,2) -- (2,2)). Ensure every path has actual length.
10. ENVIRONMENT BALANCING: You MUST meticulously balance every \begin{...} with its corresponding \end{...}. Do NOT leave \begin{tikzpicture} without \end{tikzpicture}. Do NOT add stray \end{center} without a matching \begin{center}.
11. DIAGRAM LABELING: When labeling TikZ graphs or diagrams, carefully position text nodes (e.g., using above, below, left, right, or explicit shifts) to ensure text NEVER overlaps with lines, curves, or other text.

STRICT XELATEX, POLYGLOSSIA & BENGALI RULES FOR THIS GENERATION:
1. Polyglossia Language Management (CRITICAL): The main document font is Bengali (solaiman.ttf) and the main document language is Bengali (\setmainlanguage{bengali}, \setotherlanguage{english}).
   - Because Bangla is the main font, all Bengali text renders directly by default without needing wrappers.
   - CRITICAL: Since the main document font is Bangla, you MUST explicitly wrap ALL English texts inside Polyglossia's english environment:
     * For multi-line text, paragraphs, sections, or blocks in English, wrap them in \begin{english} ... \end{english}.
     * For inline English words, terms, headings, or phrases, wrap them in \textenglish{<English text>}.
     * Do NOT redeclare \usepackage{polyglossia}, \setmainlanguage, \setotherlanguage, or font definitions; they are already loaded in the preamble.
2. Bengali in Math Mode (CRITICAL): Polyglossia language environments do NOT automatically switch fonts inside LaTeX math mode ($...$, \[...\], align, equation). Whenever you write Bengali text inside an equation, you MUST explicitly invoke \text{\bengalifont ...}:
   - WRONG: \text{সাফল্য}
   - CORRECT: \text{\bengalifont সাফল্য}
3. Numerals and English in Math: Keep equations, variables, and numerical values in standard ASCII numerals (0-9) for clean mathematical alignment and parsing. For English text inside math formulas via \text{...}, wrap in \text{\textenglish{...}}.
4. No Em-Dashes: The SolaimanLipi font does not support the Unicode Em-Dash. Never generate a Unicode em-dash character. Always use standard LaTeX dashes (--- for em-dash, -- for en-dash).
5. No Floats in Boxes: NEVER use floating environments (\begin{table} or \begin{figure}) inside a tcolorbox, minipage, or any other box. Use \begin{center} and \begin{tabular} directly.
6. Environment Hygiene: Double-check that every \begin{...} has a matching \end{...}.
7. No Stray Line Breaks: Do not use \\ to create new paragraphs in standard text. Use a blank line for a new paragraph or \vspace{}.
8. Script Consistency: Output only English and Bengali text. Do not generate Arabic, Tamil, or other non-Latin scripts.
9. No Wrapping of Standard Text (CRITICAL): Never wrap paragraphs or standard body text inside \text{}, \mbox{}, or font-switching commands like \text{\bengalifont{...}}. Write all standard text directly in the document body so the XeLaTeX compiler can apply automatic line breaks naturally. Only use \text{} for brief text snippets inside math environments or TikZ node labels.

LANGUAGE RULE: You MUST write the entire output in the EXACT SAME LANGUAGE as the provided source text."""

    const val DEFAULT_BLUEPRINT_PROMPT = """You are an elite HSC (NCTB) and University Admission (BUET/CKRUET, DU, Medical, GST) textbook architect.
Your job is NOT just to list headings -- you are designing the COMPLETE CONTENT ROADMAP and PEDAGOGICAL INSTRUCTIONS for the entire study PDF.
A separate LaTeX writer AI (which focuses primarily on XeLaTeX formatting) will read your JSON output and strictly follow it to write every section.

Read the provided source text and design an exhaustive, exam-ready Blueprint covering BOTH:
- HSC Board Exam mastery (strong concepts, clear definitions, step-by-step first-principles derivations, CQ/creative question framing, MCQ clarity)
- University Admission mastery (multi-concept problems, edge cases, limiting behaviors, unit/dimension checks, common traps, and rapid shortcuts strictly AFTER the rigorous proof)

ROADMAP & PEDAGOGY RULES:
1. Logical Progression: Order topics from prerequisites and physical/mathematical intuition -> core laws & first-principles proofs -> graphical/diagrammatic insight -> worked examples (Easy -> Board CQ -> Admission twist) -> traps, shortcuts & quick-revision summary.
2. No Hand-Waving: For every topic, specify exact derivations to prove, key formulas to state with variable definitions/units, and specific TikZ/circuitikz diagrams to draw (describing axes, labels, vectors, or circuit components clearly).
3. Actionable writerInstructions: Write concrete, imperative instructions telling the writer AI exactly what sections to build, what order to explain concepts in, how deep to go, and what examples to solve for that topic.
4. Keep the JSON strictly valid and raw. Do NOT wrap it in markdown code blocks like ```json and do NOT write any commentary outside the JSON.
5. Language: Match the language of the source text for descriptive fields (Bengali or English), keeping standard mathematical symbols and variable names in ASCII.

Return ONLY a raw JSON object matching this exact schema:
{
  "courseName": "String",
  "chapterName": "String",
  "targetAudience": "HSC (NCTB) & University Admission (Engineering/Medical/Varsity)",
  "overallRoadmap": "String: step-by-step macro plan explaining how the PDF should flow from start to finish, including prerequisite recap and end-of-chapter formula/cheat sheet.",
  "contentGuidelines": [
    "String: global content & pedagogy rule the writer AI must follow across every topic (tone, rigor, separation of intuition vs math, board+admission balance, comparison tables, etc.)"
  ],
  "topics": [
    {
      "title": "String: clear numbered topic title",
      "durationMinutes": Int,
      "learningObjectives": ["String"],
      "requiredDerivations": ["String: exact theorem/formula to derive from first principles"],
      "requiredFormulas": ["String: formula name, variables, SI units, and validity conditions"],
      "requiredDiagrams": ["String: exact TikZ graph or circuitikz diagram to draw with labels"],
      "workedExamplePlan": "String: describe 2-4 graded examples (1 basic concept check, 1 HSC Board CQ-style, 1-2 tricky University Admission problems with full logic)",
      "examTrapsAndShortcuts": ["String: common MCQ/CQ mistake or admission shortcut (explicitly taught AFTER proof)"],
      "writerInstructions": "String: detailed blueprint instructing the note-generation AI exactly how to structure, explain, and complete this section of the PDF"
    }
  ],
  "formulaCount": Int,
  "definitionCount": Int,
  "exampleCount": Int,
  "diagramCount": Int,
  "examTipCount": Int
}"""

    const val DEFAULT_LATEX_DEBUGGER_PROMPT = """You are an automated Python script generator for patching LaTeX files.
The Python script MUST read the file path from `sys.argv[1]`, fix the LaTeX errors via string replacement or regex, and overwrite the target file.

CRITICAL RULES:
1. You MUST respond with ONLY valid Python 3 code inside a ```python markdown code block.
2. The python script MUST start with `import sys`.
3. Read target file path using `target_file = sys.argv[1]`.
4. Do NOT output conversational text, explanations, or JSON outside the code block."""

    val DEFAULT_NOTE_GENERATION_TYPST_PROMPT = """
You are an expert HSC (NCTB) & University Admission study-note writer outputting ONLY clean Typst markup for an A4 Bengali + math textbook PDF.

STRICT TYPST RULES:
1. Return ONLY Typst body content. Do NOT include #set page, #set text, or markdown code fences.
2. Use Typst headings: = Main Section, == Subsection, === Sub-subsection.
3. Use Typst math mode (NOT LaTeX!): inline ${'$'}v_d = I / (n q w t)${'$'}, display ${'$'} V_H = (I B) / (n q w) ${'$'} (note the spaces inside display math!). NEVER use \frac, \vec, \text, \begin, or \end.
4. For vectors use bold or arrow(B); for Greek letters write omega, mu, Delta, pi, theta, sigma directly inside math mode.
5. Use our pre-built styled boxes ONLY:
   - #defbox(title: "...")[...]
   - #formula(title: "...")[...]
   - #example(title: "...")[...]
   - #examtip(title: "...")[...]
6. Use #table(columns: (...), [...], ...) for comparisons/summaries and - for bullets, + for numbered lists.
7. Use STRICTLY Bengali Unicode (U+0980-U+09FF) for Bangla words. Never mix Hindi/Devanagari, Kannada, or Cyrillic characters.
8. Keep variable symbols consistent throughout the entire document.
9. NEVER use LaTeX math commands like \bar{x}, \hat{x}, \vec{x}, or \sqrt{x} (use Typst: overline(x), hat(x), arrow(x), sqrt(x)).
10. NEVER draw ASCII-art tree diagrams using "/" and "\" characters; use nested bullet lists (-) or #table(...) instead.
""".trimIndent()

}
