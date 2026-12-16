package com.example.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.NotificationCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.MainActivity
import com.example.R
import com.example.engine.AssistantSessionState
import com.example.engine.TabPilotSessionCoordinator
import com.example.security.ensureReleaseAppCheckInstalled
import com.example.ui.theme.TabPilotTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

private const val TAG = "OverlayControlService"
private const val CHANNEL_ID = "tabpilot_overlay_channel"
private const val NOTIFICATION_ID = 1002

class OverlayControlService : Service() {

    companion object {
        const val ACTION_START_OVERLAY = "com.example.overlay.ACTION_START_OVERLAY"
        const val ACTION_STOP_OVERLAY = "com.example.overlay.ACTION_STOP_OVERLAY"

        fun start(context: Context) {
            val intent =
                Intent(context, OverlayControlService::class.java).apply {
                    action = ACTION_START_OVERLAY
                }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent =
                Intent(context, OverlayControlService::class.java).apply {
                    action = ACTION_STOP_OVERLAY
                }
            context.startService(intent)
        }
    }

    private lateinit var windowManager: WindowManager
    private lateinit var coordinator: TabPilotSessionCoordinator
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var bubbleView: ComposeView? = null
    private var bubbleLifecycle: OverlayLifecycleOwner? = null
    private var bubbleParams: WindowManager.LayoutParams? = null

    private var panelView: ComposeView? = null
    private var panelLifecycle: OverlayLifecycleOwner? = null

    private var teachView: ComposeView? = null
    private var teachLifecycle: OverlayLifecycleOwner? = null

    private var isPanelExpanded = false
    private var observersStarted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureReleaseAppCheckInstalled(applicationContext)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        coordinator = TabPilotSessionCoordinator.getInstance(applicationContext)
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_OVERLAY -> {
                tearDownAllWindows()
                coordinator.setOverlayActive(false)
                stopForegroundCompat()
                stopSelf()
            }

            ACTION_START_OVERLAY,
            null -> {
                if (!Settings.canDrawOverlays(this)) {
                    Log.w(TAG, "SYSTEM_ALERT_WINDOW permission not granted.")
                    coordinator.setOverlayActive(false)
                    stopSelf()
                    return START_NOT_STICKY
                }
                startForegroundCompat()
                coordinator.setOverlayActive(true)
                showBubbleWindow()
                startObserversIfNeeded()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        tearDownAllWindows()
        coordinator.setOverlayActive(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startObserversIfNeeded() {
        if (observersStarted) return
        observersStarted = true
        serviceScope.launch {
            coordinator.activeTeachHighlight.collect { step ->
                if (step != null) {
                    showTeachHighlightWindow()
                } else {
                    removeTeachHighlightWindow()
                }
            }
        }
        serviceScope.launch {
            coordinator.sessionState.collect { state ->
                when (state) {
                    is AssistantSessionState.Observing,
                    is AssistantSessionState.Executing -> {
                        if (isPanelExpanded) {
                            removePanelWindow()
                            showBubbleWindow()
                        }
                    }

                    is AssistantSessionState.AwaitingConfirmation,
                    is AssistantSessionState.BlockedBySafety,
                    is AssistantSessionState.Error -> {
                        if (!isPanelExpanded && bubbleView != null) {
                            removeBubbleWindow()
                            showPanelWindow()
                        }
                    }

                    else -> {}
                }
            }
        }
    }

    private fun showBubbleWindow() {
        if (bubbleView != null) return
        val params =
            WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    overlayWindowType(),
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT,
                )
                .apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = 32
                    y = 220
                }

        val lifecycleOwner = OverlayLifecycleOwner()
        val view =
            ComposeView(this).apply {
                lifecycleOwner.attachToView(this)
                setContent {
                    TabPilotTheme {
                        val sessionState by coordinator.sessionState.collectAsStateWithLifecycle()
                        val teachHighlight by
                            coordinator.activeTeachHighlight.collectAsStateWithLifecycle()
                        val isBusy =
                            sessionState is AssistantSessionState.Observing ||
                                sessionState is AssistantSessionState.Planning ||
                                sessionState is AssistantSessionState.Executing
                        FloatingOverlayBubble(
                            isBusy = isBusy,
                            hasTeachHighlight = teachHighlight != null,
                            onTap = { togglePanelExpanded() },
                            onDragDelta = { dx, dy ->
                                bubbleParams?.let { lp ->
                                    lp.x = (lp.x + dx.roundToInt()).coerceAtLeast(0)
                                    lp.y = (lp.y + dy.roundToInt()).coerceAtLeast(0)
                                    try {
                                        windowManager.updateViewLayout(this, lp)
                                    } catch (_: Exception) {
                                    }
                                }
                            },
                        )
                    }
                }
            }

        bubbleParams = params
        bubbleLifecycle = lifecycleOwner
        bubbleView = view
        windowManager.addView(view, params)
    }

    private fun togglePanelExpanded() {
        if (isPanelExpanded) {
            removePanelWindow()
            showBubbleWindow()
        } else {
            removeBubbleWindow()
            showPanelWindow()
        }
    }

    private fun showPanelWindow() {
        if (panelView != null) return
        isPanelExpanded = true
        val params =
            WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    overlayWindowType(),
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT,
                )
                .apply {
                    gravity = Gravity.TOP or Gravity.END
                    x = 24
                    y = 96
                }

        val lifecycleOwner = OverlayLifecycleOwner()
        val view =
            ComposeView(this).apply {
                lifecycleOwner.attachToView(this)
                setContent {
                    TabPilotTheme {
                        val commandText by coordinator.commandText.collectAsStateWithLifecycle()
                        val sessionState by coordinator.sessionState.collectAsStateWithLifecycle()
                        val voiceState by coordinator.voiceState.collectAsStateWithLifecycle()
                        val voiceNotice by coordinator.voiceStatusNotice.collectAsStateWithLifecycle()
                        val prefs by coordinator.preferences.collectAsStateWithLifecycle()
                        val caps by coordinator.capabilitiesStatus.collectAsStateWithLifecycle()
                        val teachHighlight by
                            coordinator.activeTeachHighlight.collectAsStateWithLifecycle()

                        FloatingControlPanel(
                            commandText = commandText,
                            sessionState = sessionState,
                            voiceState = voiceState,
                            preferTeachMode = prefs.preferTeachMode,
                            activeTeachHighlight = teachHighlight,
                            voiceStatusNotice = voiceNotice,
                            canControlScreen = caps.canControlScreen,
                            onOpenAccessibilitySettings = {
                                val settingsIntent =
                                    Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                startActivity(settingsIntent)
                            },
                            onCommandTextChanged = coordinator::onCommandTextChanged,
                            onToggleTeachMode = coordinator::updatePreferTeachMode,
                            onVoiceClick = {
                                coordinator.onOverlayVoiceButtonPressed(this@OverlayControlService)
                            },
                            onSubmitClick = { coordinator.submitCommand(attachedScreenshot = null) },
                            onStopClick = { coordinator.stopImmediately() },
                            onApproveConfirmation = coordinator::approvePendingAction,
                            onSkipConfirmation = coordinator::skipPendingAction,
                            onClearHighlight = coordinator::clearTeachHighlight,
                            onMinimize = { togglePanelExpanded() },
                        )
                    }
                }
            }

        panelLifecycle = lifecycleOwner
        panelView = view
        windowManager.addView(view, params)
    }

    private fun showTeachHighlightWindow() {
        if (teachView != null) return
        val params =
            WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    overlayWindowType(),
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT,
                )
                .apply { gravity = Gravity.TOP or Gravity.START }

        val lifecycleOwner = OverlayLifecycleOwner()
        val view =
            ComposeView(this).apply {
                lifecycleOwner.attachToView(this)
                setContent {
                    TabPilotTheme {
                        val highlight by
                            coordinator.activeTeachHighlight.collectAsStateWithLifecycle()
                        highlight?.let { step -> TeachOverlayCanvas(step = step) }
                    }
                }
            }

        teachLifecycle = lifecycleOwner
        teachView = view
        windowManager.addView(view, params)
    }

    private fun removeBubbleWindow() {
        bubbleView?.let { v ->
            try {
                windowManager.removeView(v)
            } catch (_: Exception) {
            }
        }
        bubbleLifecycle?.detach()
        bubbleLifecycle = null
        bubbleView = null
    }

    private fun removePanelWindow() {
        isPanelExpanded = false
        panelView?.let { v ->
            try {
                windowManager.removeView(v)
            } catch (_: Exception) {
            }
        }
        panelLifecycle?.detach()
        panelLifecycle = null
        panelView = null
    }

    private fun removeTeachHighlightWindow() {
        teachView?.let { v ->
            try {
                windowManager.removeView(v)
            } catch (_: Exception) {
            }
        }
        teachLifecycle?.detach()
        teachLifecycle = null
        teachView = null
    }

    private fun tearDownAllWindows() {
        removeTeachHighlightWindow()
        removePanelWindow()
        removeBubbleWindow()
    }

    private fun overlayWindowType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun startForegroundCompat() {
        val notification = buildOverlayNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun buildOverlayNotification(): Notification {
        val openAppIntent =
            PendingIntent.getActivity(
                this,
                11,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val stopOverlayIntent =
            PendingIntent.getService(
                this,
                12,
                Intent(this, OverlayControlService::class.java).apply {
                    action = ACTION_STOP_OVERLAY
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.overlay_notification_title))
            .setContentText(getString(R.string.overlay_notification_body))
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(0, getString(R.string.stop_overlay_button), stopOverlayIntent)
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel =
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.overlay_notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}
