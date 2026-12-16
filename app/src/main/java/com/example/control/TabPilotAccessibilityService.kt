package com.example.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private const val TAG = "TabPilotA11yService"
private const val MAX_COLLECTED_NODES = 60

data class AccessibilitySnapshot(
    val activePackage: String,
    val uiTreeSummary: String,
    val focusedOrVisiblePasswordField: Boolean,
    val screenWidthPx: Int,
    val screenHeightPx: Int,
)

class TabPilotAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var instance: TabPilotAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnectedFlow: StateFlow<Boolean> = _isConnected.asStateFlow()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
        Log.d(TAG, "TabPilotAccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // On-demand observation via rootInActiveWindow keeps overhead minimal.
    }

    override fun onInterrupt() {
        Log.w(TAG, "TabPilotAccessibilityService interrupted")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        _isConnected.value = false
        Log.d(TAG, "TabPilotAccessibilityService unbound")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        _isConnected.value = false
        super.onDestroy()
    }

    fun captureUiSnapshot(): AccessibilitySnapshot {
        val metrics = resources.displayMetrics
        val width = metrics.widthPixels.coerceAtLeast(1)
        val height = metrics.heightPixels.coerceAtLeast(1)
        val root = rootInActiveWindow
        if (root == null) {
            return AccessibilitySnapshot(
                activePackage = "Unknown",
                uiTreeSummary = "(accessibility window unavailable)",
                focusedOrVisiblePasswordField = false,
                screenWidthPx = width,
                screenHeightPx = height,
            )
        }

        val activePkg = root.packageName?.toString() ?: "Unknown"
        val lines = mutableListOf<String>()
        var passwordDetected = false
        traverseNodes(root, width, height, lines) { isPass ->
            if (isPass) passwordDetected = true
        }
        return AccessibilitySnapshot(
            activePackage = activePkg,
            uiTreeSummary = lines.joinToString(separator = "\n"),
            focusedOrVisiblePasswordField = passwordDetected,
            screenWidthPx = width,
            screenHeightPx = height,
        )
    }

    private fun traverseNodes(
        node: AccessibilityNodeInfo,
        width: Int,
        height: Int,
        lines: MutableList<String>,
        onPasswordFound: (Boolean) -> Unit,
    ) {
        if (lines.size >= MAX_COLLECTED_NODES) return

        val isPassword = node.isPassword || CoordinateMapper.isPasswordInputType(node.inputType)
        if (isPassword && (node.isFocused || node.isVisibleToUser)) {
            onPasswordFound(true)
        }

        val label =
            node.text?.toString()?.trim().takeUnless { it.isNullOrEmpty() }
                ?: node.contentDescription?.toString()?.trim().takeUnless { it.isNullOrEmpty() }
        val interesting =
            node.isClickable || node.isEditable || node.isCheckable || !label.isNullOrEmpty()

        if (interesting && node.isVisibleToUser) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            val normX = (((rect.centerX().toFloat() / width) * 1000).toInt()).coerceIn(0, 1000)
            val normY = (((rect.centerY().toFloat() / height) * 1000).toInt()).coerceIn(0, 1000)
            val safeLabel = if (isPassword) "[PASSWORD_FIELD]" else (label ?: "(unlabeled)")
            val flags = buildString {
                if (node.isClickable) append("tap ")
                if (node.isEditable) append("edit ")
                if (isPassword) append("password ")
                if (node.isChecked) append("checked ")
            }.trim()
            lines.add("[$safeLabel] ($normX,$normY) {$flags}")
        }

        for (i in 0 until node.childCount) {
            if (lines.size >= MAX_COLLECTED_NODES) break
            node.getChild(i)?.let { child ->
                traverseNodes(child, width, height, lines, onPasswordFound)
            }
        }
    }

    suspend fun performTap(x: Float, y: Float): ActionExecutionResult =
        dispatchPathGesture(
            path = Path().apply { moveTo(x, y) },
            startTimeMs = 0L,
            durationMs = 80L,
            actionLabel = "Tap (${x.toInt()}, ${y.toInt()})",
        )

    suspend fun performDoubleTap(x: Float, y: Float): ActionExecutionResult {
        val first = performTap(x, y)
        if (first !is ActionExecutionResult.Success) return first
        return dispatchPathGesture(
            path = Path().apply { moveTo(x, y) },
            startTimeMs = 110L,
            durationMs = 70L,
            actionLabel = "Double-tap (${x.toInt()}, ${y.toInt()})",
        )
    }

    suspend fun performLongPress(x: Float, y: Float): ActionExecutionResult =
        dispatchPathGesture(
            path = Path().apply { moveTo(x, y) },
            startTimeMs = 0L,
            durationMs = 650L,
            actionLabel = "Long-press (${x.toInt()}, ${y.toInt()})",
        )

    suspend fun performSwipe(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long = 360L,
    ): ActionExecutionResult =
        dispatchPathGesture(
            path =
                Path().apply {
                    moveTo(startX, startY)
                    lineTo(endX, endY)
                },
            startTimeMs = 0L,
            durationMs = durationMs.coerceIn(150L, 1200L),
            actionLabel =
                "Swipe (${startX.toInt()},${startY.toInt()}) -> (${endX.toInt()},${endY.toInt()})",
        )

    suspend fun typeTextSafely(
        text: String,
        targetX: Float?,
        targetY: Float?,
    ): ActionExecutionResult {
        val root =
            rootInActiveWindow
                ?: return ActionExecutionResult.Failed("No active window to type into.")

        val editableNode =
            findFocusedEditableNode(root)
                ?: findEditableNodeNear(root, targetX, targetY)

        if (editableNode == null) {
            return ActionExecutionResult.Failed(
                "No editable text box found on screen. Tap the input field first."
            )
        }

        if (editableNode.isPassword || CoordinateMapper.isPasswordInputType(editableNode.inputType)) {
            return ActionExecutionResult.PasswordFieldBlocked(
                "Password input detected on screen. TabPilot never types passwords."
            )
        }

        editableNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args =
            Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
        val ok = editableNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        return if (ok) {
            ActionExecutionResult.Success("Typed text into field")
        } else {
            ActionExecutionResult.Failed("Target field rejected automated text input.")
        }
    }

    fun performGlobalNavigation(globalAction: Int, label: String): ActionExecutionResult {
        val ok = performGlobalAction(globalAction)
        return if (ok) {
            ActionExecutionResult.Success("Executed $label")
        } else {
            ActionExecutionResult.Failed("Failed to execute $label")
        }
    }

    fun listInstalledAppLabels(limit: Int = 35): List<String> {
        val launcherIntent =
            Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        val activities =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.queryIntentActivities(
                    launcherIntent,
                    PackageManager.ResolveInfoFlags.of(0L),
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(launcherIntent, 0)
            }
        return activities
            .asSequence()
            .filter { it.activityInfo.packageName != packageName }
            .map { it.loadLabel(packageManager).toString().trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }
            .take(limit)
            .toList()
    }

    fun findMatchingLauncherAppLabel(appName: String): String? {
        val match = findMatchingLauncherActivity(appName) ?: return null
        return match.loadLabel(packageManager).toString().trim()
    }

    fun openAppByName(appName: String): ActionExecutionResult {
        val match = findMatchingLauncherActivity(appName)
            ?: return ActionExecutionResult.Failed("Could not find installed app matching '$appName'.")

        val label = match.loadLabel(packageManager).toString().trim().ifEmpty { appName }
        val launchIntent = packageManager.getLaunchIntentForPackage(match.activityInfo.packageName)
            ?: return ActionExecutionResult.Failed("App '$label' has no launchable screen.")

        launchIntent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        )
        return try {
            startActivity(launchIntent)
            ActionExecutionResult.Success("Opened $label")
        } catch (primaryError: Exception) {
            try {
                applicationContext.startActivity(launchIntent)
                ActionExecutionResult.Success("Opened $label")
            } catch (fallbackError: Exception) {
                Log.e(TAG, "Failed launching $label", fallbackError)
                ActionExecutionResult.Failed(
                    "Android blocked opening $label: ${fallbackError.localizedMessage ?: primaryError.localizedMessage ?: "unknown error"}"
                )
            }
        }
    }

    private fun findMatchingLauncherActivity(
        rawQuery: String,
    ): android.content.pm.ResolveInfo? {
        val normalizedQuery = normalizeAppQuery(rawQuery)
        if (normalizedQuery.isEmpty()) return null
        val compactQuery = normalizedQuery.replace(Regex("[^a-z0-9]"), "")

        val pm = packageManager
        val launcherIntent =
            Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        val activities =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }

        val candidates =
            activities.filter { it.activityInfo.packageName != packageName }.map { info ->
                val label = info.loadLabel(pm).toString().trim()
                val lowerLabel = label.lowercase()
                val compactLabel = lowerLabel.replace(Regex("[^a-z0-9]"), "")
                val pkgLower = info.activityInfo.packageName.lowercase()
                Triple(info, lowerLabel, compactLabel to pkgLower)
            }

        return candidates.firstOrNull { (_, lowerLabel, _) -> lowerLabel == normalizedQuery }?.first
            ?: candidates
                .firstOrNull { (_, _, compactAndPkg) ->
                    compactQuery.isNotEmpty() && compactAndPkg.first == compactQuery
                }
                ?.first
            ?: candidates
                .firstOrNull { (_, lowerLabel, _) ->
                    lowerLabel.contains(normalizedQuery) || normalizedQuery.contains(lowerLabel)
                }
                ?.first
            ?: candidates
                .firstOrNull { (_, _, compactAndPkg) ->
                    val (compactLabel, pkgLower) = compactAndPkg
                    compactQuery.length >= 3 &&
                        (compactLabel.contains(compactQuery) ||
                            compactQuery.contains(compactLabel) ||
                            pkgLower.contains(compactQuery))
                }
                ?.first
    }

    private fun normalizeAppQuery(raw: String): String {
        val stripped =
            raw.trim()
                .lowercase()
                .replace(Regex("^(?:please\\s+)?(?:open|launch|start|run)\\s+"), "")
                .replace(Regex("^the\\s+"), "")
                .replace(Regex("\\s+(?:app|application|please)$"), "")
                .trim()
        return stripped
    }

    suspend fun captureAccessibilityScreenshot(): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return suspendCancellableCoroutine { cont ->
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val hwBitmap =
                            Bitmap.wrapHardwareBuffer(
                                screenshot.hardwareBuffer,
                                screenshot.colorSpace,
                            )
                        val softwareCopy = hwBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                        hwBitmap?.recycle()
                        screenshot.hardwareBuffer.close()
                        val scaled =
                            if (softwareCopy != null) {
                                val maxDim = maxOf(softwareCopy.width, softwareCopy.height)
                                if (maxDim > 640) {
                                    val ratio = 640f / maxDim.toFloat()
                                    val targetW = (softwareCopy.width * ratio).toInt().coerceAtLeast(1)
                                    val targetH = (softwareCopy.height * ratio).toInt().coerceAtLeast(1)
                                    val resized = Bitmap.createScaledBitmap(softwareCopy, targetW, targetH, true)
                                    if (resized !== softwareCopy) softwareCopy.recycle()
                                    resized
                                } else {
                                    softwareCopy
                                }
                            } else {
                                null
                            }
                        if (cont.isActive) cont.resume(scaled)
                    }

                    override fun onFailure(errorCode: Int) {
                        Log.w(TAG, "Accessibility takeScreenshot failed with code=$errorCode")
                        if (cont.isActive) cont.resume(null)
                    }
                },
            )
        }
    }

    private suspend fun dispatchPathGesture(
        path: Path,
        startTimeMs: Long,
        durationMs: Long,
        actionLabel: String,
    ): ActionExecutionResult =
        suspendCancellableCoroutine { cont: CancellableContinuation<ActionExecutionResult> ->
            val stroke = GestureDescription.StrokeDescription(path, startTimeMs, durationMs)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            val dispatched =
                dispatchGesture(
                    gesture,
                    object : GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            if (cont.isActive) {
                                cont.resume(ActionExecutionResult.Success(actionLabel))
                            }
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            if (cont.isActive) {
                                cont.resume(
                                    ActionExecutionResult.Failed("$actionLabel was cancelled.")
                                )
                            }
                        }
                    },
                    null,
                )
            if (!dispatched && cont.isActive) {
                cont.resume(ActionExecutionResult.Failed("System rejected gesture: $actionLabel"))
            }
        }

    private fun findFocusedEditableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable) return focused
        return null
    }

    private fun findEditableNodeNear(
        node: AccessibilityNodeInfo,
        targetX: Float?,
        targetY: Float?,
    ): AccessibilityNodeInfo? {
        val candidates = mutableListOf<AccessibilityNodeInfo>()
        collectEditableNodes(node, candidates)
        if (candidates.isEmpty()) return null
        if (targetX == null || targetY == null) return candidates.first()

        return candidates.minByOrNull { candidate ->
            val rect = Rect()
            candidate.getBoundsInScreen(rect)
            val dx = rect.centerX() - targetX
            val dy = rect.centerY() - targetY
            dx * dx + dy * dy
        }
    }

    private fun collectEditableNodes(
        node: AccessibilityNodeInfo,
        out: MutableList<AccessibilityNodeInfo>,
    ) {
        if (node.isEditable && node.isVisibleToUser) {
            out.add(node)
        }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { collectEditableNodes(it, out) }
        }
    }
}
