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
            installedApps = a11yService?.listInstalledAppLabels().orEmpty(),
        )
    }

    override suspend fun tryFastDirectStep(goal: String): PlannedToolStep? {
        val a11yService = TabPilotAccessibilityService.instance ?: return null
        val lower = goal.trim().lowercase().replace(Regex("[.!?]+$"), "").trim()
        if (lower.isEmpty()) return null

        if (lower in setOf("back", "go back", "navigate back")) {
            return PlannedToolStep(
                tool = AssistantToolType.BACK,
                summary = "Go Back",
                targetLabel = "Back",
                reasoning = "Direct navigation command.",
            )
        }
        if (lower in setOf("home", "go home", "go to home", "home screen")) {
            return PlannedToolStep(
                tool = AssistantToolType.HOME,
                summary = "Go to Home screen",
                targetLabel = "Home",
                reasoning = "Direct navigation command.",
            )
        }
        if (
            lower in
                setOf(
                    "clear recent",
                    "clear recents",
                    "clear recent screen",
                    "clear recent apps",
                    "close all recent apps",
                    "close recent apps",
                    "close all apps",
                )
        ) {
            return PlannedToolStep(
                tool = AssistantToolType.CLEAR_RECENTS,
                summary = "Clear recent apps screen",
                targetLabel = "Clear all",
                reasoning = "Direct recent apps clear command.",
            )
        }
        if (
            lower in
                setOf(
                    "recents",
                    "recent",
                    "recent apps",
                    "recent screen",
                    "open recents",
                    "open recent apps",
                    "open recent screen",
                    "show recents",
                )
        ) {
            return PlannedToolStep(
                tool = AssistantToolType.RECENTS,
                summary = "Open Recent Apps screen",
                targetLabel = "Recent Apps",
                reasoning = "Direct recents navigation command.",
            )
        }
        if (lower in setOf("notifications", "open notifications", "show notifications", "notification shade")) {
            return PlannedToolStep(
                tool = AssistantToolType.NOTIFICATIONS,
                summary = "Open Notifications panel",
                targetLabel = "Notifications",
                reasoning = "Direct notifications command.",
            )
        }
        if (lower in setOf("quick settings", "open quick settings", "show quick settings")) {
            return PlannedToolStep(
                tool = AssistantToolType.QUICK_SETTINGS,
                summary = "Open Quick Settings",
                targetLabel = "Quick Settings",
                reasoning = "Direct quick settings command.",
            )
        }

        val compoundMarkers =
            listOf(
                " and ",
                " then ",
                " to ",
                " search ",
                " tap ",
                " click ",
                " type ",
                " ask ",
                " scroll ",
                " write ",
                " send ",
                " delete ",
                " message ",
                " setting",
                " wi-fi",
                " wifi",
                " bluetooth",
            )
        if (compoundMarkers.any { it in lower }) {
            return null
        }

        val clearExceptMatch =
            Regex(
                "^(?:please\\s+)?(?:clear|close)(?:\\s+all)?\\s+recents?(?:\\s+apps?|\\s+screen)?\\s+(?:except|but|keep|keeping)\\s+(.+)$"
            ).matchEntire(lower)
        if (clearExceptMatch != null) {
            val rawKeep = clearExceptMatch.groupValues[1].trim()
            val matchedLabel = a11yService.findMatchingLauncherAppLabel(rawKeep) ?: return null
            return PlannedToolStep(
                tool = AssistantToolType.CLEAR_RECENTS,
                summary = "Clear recent apps except $matchedLabel",
                targetLabel = matchedLabel,
                appName = matchedLabel,
                reasoning = "Direct selective recent apps clear keeping '$matchedLabel'.",
            )
        }

        val openPrefixRegex = Regex("^(?:please\\s+)?(?:open|launch|start|run)\\s+.+")
        if (!openPrefixRegex.matches(lower)) {
            return null
        }

        val matchedLabel = a11yService.findMatchingLauncherAppLabel(lower) ?: return null
        return PlannedToolStep(
            tool = AssistantToolType.OPEN_APP,
            summary = "Open $matchedLabel",
            targetLabel = matchedLabel,
            appName = matchedLabel,
            reasoning = "Instant launch of installed app '$matchedLabel'.",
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
                a11yService.performTap(p.x, p.y, targetLabel = step.targetLabel)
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
                a11yService.typeTextSafely(
                    text = text,
                    targetX = targetPoint?.x,
                    targetY = targetPoint?.y,
                    pressEnter = step.pressEnter,
                )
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

            AssistantToolType.RECENTS ->
                a11yService.performGlobalNavigation(
                    AccessibilityService.GLOBAL_ACTION_RECENTS,
                    "Recent Apps",
                )

            AssistantToolType.CLEAR_RECENTS -> a11yService.clearRecentApps(step.appName)

            AssistantToolType.NOTIFICATIONS ->
                a11yService.performGlobalNavigation(
                    AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS,
                    "Notifications",
                )

            AssistantToolType.QUICK_SETTINGS ->
                a11yService.performGlobalNavigation(
                    AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS,
                    "Quick Settings",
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
