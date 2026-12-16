package com.example.control

import com.example.model.PlannedToolStep
import com.example.model.ScreenObservation

sealed interface ActionExecutionResult {
    data class Success(val message: String) : ActionExecutionResult

    data class PasswordFieldBlocked(val reason: String) : ActionExecutionResult

    data class Failed(val reason: String) : ActionExecutionResult
}

data class ControlCapabilitiesStatus(
    val accessibilityEnabled: Boolean = false,
    val mediaProjectionActive: Boolean = false,
    val accessibilityScreenshotSupported: Boolean = false,
    val androidSdkInt: Int = 0,
) {
    val canCaptureScreen: Boolean
        get() = mediaProjectionActive || (accessibilityEnabled && accessibilityScreenshotSupported)

    val canControlScreen: Boolean
        get() = accessibilityEnabled
}

interface DeviceController {
    suspend fun captureCurrentObservation(): ScreenObservation

    suspend fun executeStep(step: PlannedToolStep, screenWidthPx: Int, screenHeightPx: Int): ActionExecutionResult

    suspend fun tryFastDirectStep(goal: String): PlannedToolStep? = null
}
