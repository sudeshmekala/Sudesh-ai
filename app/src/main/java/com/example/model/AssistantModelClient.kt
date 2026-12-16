package com.example.model

sealed interface ModelPlanResult {
    data class Success(val step: PlannedToolStep, val modelUsed: String) : ModelPlanResult

    data class Error(val message: String, val isTransient: Boolean = false) : ModelPlanResult
}

/**
 * Decoupled AI model interface so Gemini / Firebase AI Logic stays isolated from
 * Accessibility, MediaProjection, and Compose UI layers.
 */
interface AssistantModelClient {
    suspend fun planNextStep(
        goal: String,
        customInstructions: String,
        preferTeachMode: Boolean,
        observation: ScreenObservation,
        recentSteps: List<String>,
    ): ModelPlanResult
}
