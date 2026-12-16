package com.example.control

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Bitmap
import com.example.model.AssistantToolType
import com.example.model.PlannedToolStep
import com.example.model.ScreenObservation

class AndroidDeviceController(private val context: Context) : DeviceController {

    override suspend fun captureCurrentObservation(): ScreenObservation {
        val a11yService = TabPilotAccessibilityService.instance
        val captureService = ScreenCaptureService.instance

        val snapshot = a11yService?.captureUiSnapshot()
        var bitmap: Bitmap? = captureService?.captureLatestBitmap()
        if (bitmap == null && a11yService != null) {
            bitmap = a11yService.captureAccessibilityScreenshot()
        }

        val metrics = context.resources.displayMetrics
        return ScreenObservation(
            screenshot = bitmap,
            activeAppName = snapshot?.activePackage ?: "Unknown",
            screenTextSummary = snapshot?.uiTreeSummary.orEmpty(),
            screenWidthPx = snapshot?.screenWidthPx ?: metrics.widthPixels.coerceAtLeast(1),
            screenHeightPx = snapshot?.screenHeightPx ?: metrics.heightPixels.coerceAtLeast(1),
            targetFieldIsPassword = snapshot?.focusedOrVisiblePasswordField ?: false,
        )
    }

    override suspend fun executeStep(
        step: PlannedToolStep,
        screenWidthPx: Int,
        screenHeightPx: Int,
    ): ActionExecutionResult {
        val a11yService =
            TabPilotAccessibilityService.instance
                ?: return ActionExecutionResult.Failed(
                    "Accessibility Service is not enabled. Enable TabPilot in Android Accessibility settings first."
                )

        return when (step.tool) {
            AssistantToolType.TAP -> {
                val p = CoordinateMapper.toPixelPoint(step.normX, step.normY, screenWidthPx, screenHeightPx)
                a11yService.performTap(p.x, p.y)
            }

            AssistantToolType.DOUBLE_TAP -> {
                val p = CoordinateMapper.toPixelPoint(step.normX, step.normY, screenWidthPx, screenHeightPx)
                a11yService.performDoubleTap(p.x, p.y)
            }

            AssistantToolType.LONG_PRESS -> {
                val p = CoordinateMapper.toPixelPoint(step.normX, step.normY, screenWidthPx, screenHeightPx)
                a11yService.performLongPress(p.x, p.y)
            }

            AssistantToolType.SWIPE,
            AssistantToolType.SCROLL -> {
                val start =
                    CoordinateMapper.toPixelPoint(
                        step.normX ?: 500,
                        step.normY ?: 700,
                        screenWidthPx,
                        screenHeightPx,
                    )
                val end =
                    CoordinateMapper.toPixelPoint(
                        step.endNormX ?: (step.normX ?: 500),
                        step.endNormY ?: 300,
                        screenWidthPx,
                        screenHeightPx,
                    )
                a11yService.performSwipe(start.x, start.y, end.x, end.y)
            }

            AssistantToolType.TYPE_TEXT -> {
                val text =
                    step.textToType
                        ?: return ActionExecutionResult.Failed("No text was provided to type.")
                val targetPoint =
                    if (step.normX != null && step.normY != null) {
                        CoordinateMapper.toPixelPoint(step.normX, step.normY, screenWidthPx, screenHeightPx)
                    } else {
                        null
                    }
                a11yService.typeTextSafely(text, targetPoint?.x, targetPoint?.y)
            }

            AssistantToolType.BACK ->
                a11yService.performGlobalNavigation(
                    AccessibilityService.GLOBAL_ACTION_BACK,
                    "Back",
                )

            AssistantToolType.HOME ->
                a11yService.performGlobalNavigation(
                    AccessibilityService.GLOBAL_ACTION_HOME,
                    "Home",
                )

            AssistantToolType.OPEN_APP -> {
                val app =
                    step.appName
                        ?: return ActionExecutionResult.Failed("No app name specified to open.")
                a11yService.openAppByName(app)
            }

            AssistantToolType.HIGHLIGHT_TEACH,
            AssistantToolType.ASK_CONFIRMATION,
            AssistantToolType.DONE,
            AssistantToolType.CANNOT_COMPLETE ->
                ActionExecutionResult.Success(step.summary)
        }
    }
}
