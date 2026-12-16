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
import android.view.accessibility.AccessibilityWindowInfo
import com.example.security.ensureReleaseAppCheckInstalled
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private const val TAG = "TabPilotA11yService"
private const val MAX_COLLECTED_NODES = 100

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
        ensureReleaseAppCheckInstalled(applicationContext)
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
        val root = findTargetAppRoot()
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

    private fun findTargetAppRoot(): AccessibilityNodeInfo? {
        val allWindows =
            try {
                windows.orEmpty()
            } catch (_: Exception) {
                emptyList()
            }

        val appRoot =
            allWindows
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .sortedByDescending { it.layer }
                .mapNotNull { it.root }
                .firstOrNull { root ->
                    val pkg = root.packageName?.toString()
                    !pkg.isNullOrBlank() && pkg != packageName
                }
        if (appRoot != null) return appRoot

        val nonSelfRoot =
            allWindows
                .sortedByDescending { it.layer }
                .mapNotNull { it.root }
                .firstOrNull { root ->
                    val pkg = root.packageName?.toString()
                    !pkg.isNullOrBlank() && pkg != packageName && pkg != "com.android.systemui"
                }
        if (nonSelfRoot != null) return nonSelfRoot

        val anyNonSelfRoot =
            allWindows
                .sortedByDescending { it.layer }
                .mapNotNull { it.root }
                .firstOrNull { root -> root.packageName?.toString() != packageName }
        if (anyNonSelfRoot != null) return anyNonSelfRoot

        return rootInActiveWindow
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
            node.isClickable ||
                node.isEditable ||
                node.isCheckable ||
                node.isScrollable ||
                !label.isNullOrEmpty()

        if (interesting && node.isVisibleToUser) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            val normX = (((rect.centerX().toFloat() / width) * 1000).toInt()).coerceIn(0, 1000)
            val normY = (((rect.centerY().toFloat() / height) * 1000).toInt()).coerceIn(0, 1000)
            val safeLabel = if (isPassword) "[PASSWORD_FIELD]" else (label ?: "(unlabeled)")
            @Suppress("DEPRECATION")
            val checkedFlag = node.isChecked
            val flags = buildString {
                if (node.isClickable) append("tap ")
                if (node.isEditable) append("edit ")
                if (node.isScrollable) append("scroll ")
                if (isPassword) append("password ")
                if (checkedFlag) append("checked ")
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

    suspend fun performTap(
        x: Float,
        y: Float,
        targetLabel: String? = null,
    ): ActionExecutionResult {
        val gestureResult =
            dispatchPathGesture(
                path = Path().apply { moveTo(x, y) },
                startTimeMs = 0L,
                durationMs = 80L,
                actionLabel = "Tap (${x.toInt()}, ${y.toInt()})",
            )
        if (gestureResult is ActionExecutionResult.Success) {
            return gestureResult
        }
        if (!targetLabel.isNullOrBlank() && clickNodeByLabel(targetLabel)) {
            return ActionExecutionResult.Success("Clicked $targetLabel")
        }
        return gestureResult
    }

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
        pressEnter: Boolean = false,
    ): ActionExecutionResult {
        var root =
            findTargetAppRoot()
                ?: return ActionExecutionResult.Failed("No active window to type into.")

        var editableNode =
            findFocusedEditableNode(root)
                ?: findEditableNodeNear(root, targetX, targetY)

        if (editableNode == null && targetX != null && targetY != null) {
            performTap(targetX, targetY)
            delay(250L)
            root = findTargetAppRoot() ?: root
            editableNode =
                findFocusedEditableNode(root)
                    ?: findEditableNodeNear(root, targetX, targetY)
        }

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
        if (!ok) {
            return ActionExecutionResult.Failed("Target field rejected automated text input.")
        }
        if (pressEnter && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            delay(100L)
            editableNode.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
        return ActionExecutionResult.Success("Typed text into field")
    }

    fun performGlobalNavigation(globalAction: Int, label: String): ActionExecutionResult {
        val ok = performGlobalAction(globalAction)
        return if (ok) {
            ActionExecutionResult.Success("Executed $label")
        } else {
            ActionExecutionResult.Failed("Failed to execute $label")
        }
    }

    suspend fun clearRecentApps(exceptAppName: String? = null): ActionExecutionResult {
        val keepLabel =
            exceptAppName?.trim()?.takeIf { it.isNotEmpty() }?.let { requested ->
                findMatchingLauncherAppLabel(requested)
                    ?: return ActionExecutionResult.Failed(
                        "Could not find installed app matching '$requested' to keep open."
                    )
            }

        val opened = performGlobalAction(GLOBAL_ACTION_RECENTS)
        if (!opened) {
            return ActionExecutionResult.Failed("Could not open Recent Apps screen.")
        }
        delay(650L)

        val clearLabels = listOf("clear all", "close all", "clear recent", "dismiss all", "clear everything")
        var cleared = clickFirstMatchingNodeAcrossWindows(clearLabels)

        if (!cleared) {
            // On stock Android 12/13 tablets (Lenovo Tab M10 Plus), "Clear all" sits at the left end of the carousel.
            val metrics = resources.displayMetrics
            val w = metrics.widthPixels.toFloat().coerceAtLeast(100f)
            val h = metrics.heightPixels.toFloat().coerceAtLeast(100f)
            for (attempt in 0 until 3) {
                performSwipe(
                    startX = w * 0.2f,
                    startY = h * 0.5f,
                    endX = w * 0.85f,
                    endY = h * 0.5f,
                    durationMs = 260L,
                )
                delay(380L)
                if (clickFirstMatchingNodeAcrossWindows(clearLabels)) {
                    cleared = true
                    break
                }
            }
        }

        if (!cleared) {
            return if (keepLabel != null) {
                ActionExecutionResult.Success(
                    "Opened Recent Apps (couldn't find Clear all automatically; keeping $keepLabel)"
                )
            } else {
                ActionExecutionResult.Success(
                    "Opened Recent Apps (tap Clear all or swipe cards up if hidden)"
                )
            }
        }

        if (keepLabel != null) {
            delay(350L)
            return when (val relaunch = openAppByName(keepLabel)) {
                is ActionExecutionResult.Success ->
                    ActionExecutionResult.Success("Cleared recent apps except $keepLabel")
                else -> relaunch
            }
        }
        return ActionExecutionResult.Success("Cleared recent apps")
    }

    private suspend fun clickFirstMatchingNodeAcrossWindows(queries: List<String>): Boolean {
        val allRoots =
            try {
                windows.orEmpty().mapNotNull { it.root }
            } catch (_: Exception) {
                listOfNotNull(rootInActiveWindow)
            }
        for (root in allRoots) {
            if (root.packageName?.toString() == packageName) continue
            val match = findNodeMatchingAnyLabel(root, queries) ?: continue
            var clickable: AccessibilityNodeInfo? = match
            while (clickable != null && !clickable.isClickable) {
                clickable = clickable.parent
            }
            if (clickable != null && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            val rect = Rect()
            match.getBoundsInScreen(rect)
            if (!rect.isEmpty) {
                val res =
                    dispatchPathGesture(
                        path = Path().apply { moveTo(rect.centerX().toFloat(), rect.centerY().toFloat()) },
                        startTimeMs = 0L,
                        durationMs = 80L,
                        actionLabel = "Click ${match.text ?: match.contentDescription ?: "button"}",
                    )
                if (res is ActionExecutionResult.Success) return true
            }
        }
        return false
    }

    private fun clickNodeByLabel(targetLabel: String): Boolean {
        val root = findTargetAppRoot() ?: return false
        val match = findNodeMatchingAnyLabel(root, listOf(targetLabel.trim().lowercase())) ?: return false
        var clickable: AccessibilityNodeInfo? = match
        while (clickable != null && !clickable.isClickable) {
            clickable = clickable.parent
        }
        return clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    private fun findNodeMatchingAnyLabel(
        node: AccessibilityNodeInfo,
        lowerQueries: List<String>,
    ): AccessibilityNodeInfo? {
        val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
        val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
        if (lowerQueries.any { q -> q.isNotEmpty() && (text == q || desc == q || text.contains(q) || desc.contains(q)) }) {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findNodeMatchingAnyLabel(child, lowerQueries)
            if (found != null) return found
        }
        return null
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
