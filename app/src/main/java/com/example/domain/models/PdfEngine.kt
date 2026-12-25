package com.example.domain.models

enum class PdfEngine(
    val displayName: String,
    val badge: String,
    val subtitle: String,
    val fileExtension: String
) {
    XELATEX(
        displayName = "XeLaTeX",
        badge = "TEX",
        subtitle = "Termux · Best for chemfig / circuitikz",
        fileExtension = "tex"
    ),
    TYPST(
        displayName = "Typst",
        badge = "TYPST",
        subtitle = "Built-in · Fast · No Termux needed",
        fileExtension = "typ"
    );

    companion object {
        fun fromString(value: String?): PdfEngine {
            return entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: XELATEX
        }
    }
}
