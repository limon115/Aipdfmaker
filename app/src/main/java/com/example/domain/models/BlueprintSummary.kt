package com.example.domain.models

import kotlinx.serialization.Serializable

@Serializable
data class BlueprintSummary(
    val courseName: String = "",
    val chapterName: String = "",
    val targetAudience: String = "HSC (NCTB) & University Admission",
    val overallRoadmap: String = "",
    val contentGuidelines: List<String> = emptyList(),
    val topics: List<Topic> = emptyList(),
    val formulaCount: Int = 0,
    val definitionCount: Int = 0,
    val exampleCount: Int = 0,
    val diagramCount: Int = 0,
    val examTipCount: Int = 0
)

@Serializable
data class Topic(
    val title: String = "",
    val durationMinutes: Int = 0,
    val learningObjectives: List<String> = emptyList(),
    val requiredDerivations: List<String> = emptyList(),
    val requiredFormulas: List<String> = emptyList(),
    val requiredDiagrams: List<String> = emptyList(),
    val workedExamplePlan: String = "",
    val examTrapsAndShortcuts: List<String> = emptyList(),
    val writerInstructions: String = ""
)
