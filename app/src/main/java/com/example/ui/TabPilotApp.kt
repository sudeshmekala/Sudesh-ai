package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.control.ControlCapabilitiesStatus
import com.example.control.ScreenCaptureService
import com.example.data.ActionLogEntity
import com.example.data.AssistantPreferences
import com.example.engine.AssistantSessionState
import com.example.model.ActionSpeed
import com.example.overlay.OverlayControlService
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.SlateCanvas
import com.example.ui.theme.SlateSurface
import com.example.voice.VoiceListeningState

@Composable
fun TabPilotApp(viewModel: TabPilotViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val sessionState by viewModel.sessionState.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val voiceStatusNotice by viewModel.voiceStatusNotice.collectAsStateWithLifecycle()
    val capabilities by viewModel.capabilitiesStatus.collectAsStateWithLifecycle()
    val overlayActive by viewModel.overlayActive.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val actionLogs by viewModel.actionLogs.collectAsStateWithLifecycle()
    val commandText by viewModel.commandText.collectAsStateWithLifecycle()
    val attachedScreenshot by viewModel.attachedScreenshot.collectAsStateWithLifecycle()
    val screenshotError by viewModel.screenshotError.collectAsStateWithLifecycle()

    var overlayPermissionGranted by remember {
        mutableStateOf(Settings.canDrawOverlays(context))
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                overlayPermissionGranted = Settings.canDrawOverlays(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val photoPickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickVisualMedia(),
            onResult = { uri -> uri?.let { viewModel.attachScreenshotFromUri(it) } },
        )

    val mediaProjectionLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartActivityForResult(),
            onResult = { result ->
                val data = result.data
                if (result.resultCode == Activity.RESULT_OK && data != null) {
                    ScreenCaptureService.startCapture(context, result.resultCode, data)
                }
            },
        )

    val launchProjectionConsent = {
        val manager =
            context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjectionLauncher.launch(manager.createScreenCaptureIntent())
    }

    val notificationPermissionLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission(),
            onResult = { launchProjectionConsent() },
        )

    val recordAudioPermissionLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission(),
            onResult = { granted ->
                if (granted) {
                    viewModel.onVoiceButtonPressed()
                } else {
                    viewModel.onVoicePermissionDenied()
                }
            },
        )

    val onVoiceClick = {
        if (
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        ) {
            viewModel.onVoiceButtonPressed()
        } else {
            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val onStartCaptureClick = {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            launchProjectionConsent()
        }
    }

    val onToggleOverlayClick = {
        if (!Settings.canDrawOverlays(context)) {
            context.startActivity(
                Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${context.packageName}"),
                    )
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } else if (overlayActive) {
            OverlayControlService.stop(context)
        } else {
            OverlayControlService.start(context)
        }
    }

    TabPilotScreen(
        sessionState = sessionState,
        voiceState = voiceState,
        voiceStatusNotice = voiceStatusNotice,
        capabilities = capabilities,
        overlayPermissionGranted = overlayPermissionGranted,
        overlayActive = overlayActive,
        preferences = preferences,
        actionLogs = actionLogs,
        commandText = commandText,
        attachedScreenshot = attachedScreenshot,
        screenshotError = screenshotError,
        onCommandTextChanged = viewModel::onCommandTextChanged,
        onQuickPromptSelected = viewModel::selectQuickPrompt,
        onToggleTeachMode = viewModel::updatePreferTeachMode,
        onAttachScreenshotClick = {
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        },
        onClearScreenshotClick = viewModel::clearAttachedScreenshot,
        onVoiceClick = onVoiceClick,
        onOpenAccessibilitySettings = {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        },
        onOpenAppInfo = {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        },
        onStartCapture = onStartCaptureClick,
        onStopCapture = { ScreenCaptureService.stopCapture(context) },
        onToggleOverlay = onToggleOverlayClick,
        onSubmitCommand = { viewModel.submitTypedCommand() },
        onStopClick = { viewModel.stopImmediately() },
        onApproveConfirmation = viewModel::approvePendingAction,
        onSkipConfirmation = viewModel::skipPendingAction,
        onCustomInstructionsChange = viewModel::updateCustomInstructions,
        onActionSpeedChange = viewModel::updateActionSpeed,
        onSpeakStepsAloudChange = viewModel::updateSpeakStepsAloud,
        onClearLogs = viewModel::clearActionLogs,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabPilotScreen(
    sessionState: AssistantSessionState,
    voiceState: VoiceListeningState,
    voiceStatusNotice: String?,
    capabilities: ControlCapabilitiesStatus,
    overlayPermissionGranted: Boolean,
    overlayActive: Boolean,
    preferences: AssistantPreferences,
    actionLogs: List<ActionLogEntity>,
    commandText: String,
    attachedScreenshot: android.graphics.Bitmap?,
    screenshotError: String?,
    onCommandTextChanged: (String) -> Unit,
    onQuickPromptSelected: (String) -> Unit,
    onToggleTeachMode: (Boolean) -> Unit,
    onAttachScreenshotClick: () -> Unit,
    onClearScreenshotClick: () -> Unit,
    onVoiceClick: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onStartCapture: () -> Unit,
    onStopCapture: () -> Unit,
    onToggleOverlay: () -> Unit,
    onSubmitCommand: () -> Unit,
    onStopClick: () -> Unit,
    onApproveConfirmation: () -> Unit,
    onSkipConfirmation: () -> Unit,
    onCustomInstructionsChange: (String) -> Unit,
    onActionSpeedChange: (ActionSpeed) -> Unit,
    onSpeakStepsAloudChange: (Boolean) -> Unit,
    onClearLogs: () -> Unit,
) {
    var compactTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var sidePaneTabIndex by rememberSaveable { mutableIntStateOf(0) }
    val isBusy =
        sessionState is AssistantSessionState.Observing ||
            sessionState is AssistantSessionState.Planning ||
            sessionState is AssistantSessionState.Executing

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isTabletWide = maxWidth >= 720.dp

        Scaffold(
            containerColor = SlateCanvas,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopTelemetryBar(
                    isBusy = isBusy,
                    onStopClick = onStopClick,
                )
            },
            bottomBar = {
                if (!isTabletWide) {
                    NavigationBar(
                        containerColor = SlateSurface,
                        windowInsets = WindowInsets.navigationBars,
                    ) {
                        NavigationBarItem(
                            selected = compactTabIndex == 0,
                            onClick = { compactTabIndex = 0 },
                            icon = { Icon(Icons.Filled.Terminal, contentDescription = null) },
                            label = { Text(stringResource(R.string.console_tab)) },
                            modifier = Modifier.testTag("nav_console"),
                        )
                        NavigationBarItem(
                            selected = compactTabIndex == 1,
                            onClick = { compactTabIndex = 1 },
                            icon = { Icon(Icons.Filled.History, contentDescription = null) },
                            label = { Text(stringResource(R.string.logs_tab)) },
                            modifier = Modifier.testTag("nav_logs"),
                        )
                        NavigationBarItem(
                            selected = compactTabIndex == 2,
                            onClick = { compactTabIndex = 2 },
                            icon = { Icon(Icons.Filled.Tune, contentDescription = null) },
                            label = { Text(stringResource(R.string.settings_tab)) },
                            modifier = Modifier.testTag("nav_preferences"),
                        )
                    }
                }
            },
        ) { innerPadding ->
            if (isTabletWide) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(innerPadding).padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Column(
                        modifier =
                            Modifier.weight(1.15f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        StageRoadmapStrip()
                        HeroTelemetryBanner()
                        DeviceSetupCard(
                            capabilities = capabilities,
                            overlayPermissionGranted = overlayPermissionGranted,
                            overlayActive = overlayActive,
                            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                            onOpenAppInfo = onOpenAppInfo,
                            onStartCapture = onStartCapture,
                            onStopCapture = onStopCapture,
                            onToggleOverlay = onToggleOverlay,
                        )
                        CommandComposerCard(
                            commandText = commandText,
                            preferTeachMode = preferences.preferTeachMode,
                            attachedScreenshot = attachedScreenshot,
                            screenshotError = screenshotError,
                            voiceState = voiceState,
                            voiceStatusNotice = voiceStatusNotice,
                            isBusy = isBusy,
                            canControlLive = capabilities.canControlScreen,
                            onCommandTextChanged = onCommandTextChanged,
                            onQuickPromptSelected = onQuickPromptSelected,
                            onToggleTeachMode = onToggleTeachMode,
                            onAttachScreenshotClick = onAttachScreenshotClick,
                            onClearScreenshotClick = onClearScreenshotClick,
                            onVoiceClick = onVoiceClick,
                            onSubmitClick = onSubmitCommand,
                        )
                        SessionResultCard(
                            sessionState = sessionState,
                            attachedScreenshot = attachedScreenshot,
                            onApproveConfirmation = onApproveConfirmation,
                            onSkipConfirmation = onSkipConfirmation,
                            onStopClick = onStopClick,
                        )
                    }

                    Column(
                        modifier = Modifier.weight(0.85f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SecondaryTabRow(
                            selectedTabIndex = sidePaneTabIndex,
                            containerColor = SlateSurface,
                            contentColor = CyanElectric,
                        ) {
                            Tab(
                                selected = sidePaneTabIndex == 0,
                                onClick = { sidePaneTabIndex = 0 },
                                text = { Text(stringResource(R.string.logs_tab)) },
                                modifier = Modifier.testTag("side_tab_logs"),
                            )
                            Tab(
                                selected = sidePaneTabIndex == 1,
                                onClick = { sidePaneTabIndex = 1 },
                                text = { Text(stringResource(R.string.settings_tab)) },
                                modifier = Modifier.testTag("side_tab_preferences"),
                            )
                        }

                        if (sidePaneTabIndex == 0) {
                            ActionLogPanel(
                                logs = actionLogs,
                                onClearLogs = onClearLogs,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            PreferencesPanel(
                                preferences = preferences,
                                onCustomInstructionsChange = onCustomInstructionsChange,
                                onActionSpeedChange = onActionSpeedChange,
                                onSpeakStepsAloudChange = onSpeakStepsAloudChange,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            } else {
                when (compactTabIndex) {
                    0 -> {
                        Column(
                            modifier =
                                Modifier.fillMaxSize()
                                    .padding(innerPadding)
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                                    .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            StageRoadmapStrip()
                            HeroTelemetryBanner()
                            DeviceSetupCard(
                                capabilities = capabilities,
                                overlayPermissionGranted = overlayPermissionGranted,
                                overlayActive = overlayActive,
                                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                                onOpenAppInfo = onOpenAppInfo,
                                onStartCapture = onStartCapture,
                                onStopCapture = onStopCapture,
                                onToggleOverlay = onToggleOverlay,
                            )
                            CommandComposerCard(
                                commandText = commandText,
                                preferTeachMode = preferences.preferTeachMode,
                                attachedScreenshot = attachedScreenshot,
                                screenshotError = screenshotError,
                                voiceState = voiceState,
                                voiceStatusNotice = voiceStatusNotice,
                                isBusy = isBusy,
                                canControlLive = capabilities.canControlScreen,
                                onCommandTextChanged = onCommandTextChanged,
                                onQuickPromptSelected = onQuickPromptSelected,
                                onToggleTeachMode = onToggleTeachMode,
                                onAttachScreenshotClick = onAttachScreenshotClick,
                                onClearScreenshotClick = onClearScreenshotClick,
                                onVoiceClick = onVoiceClick,
                                onSubmitClick = onSubmitCommand,
                            )
                            SessionResultCard(
                                sessionState = sessionState,
                                attachedScreenshot = attachedScreenshot,
                                onApproveConfirmation = onApproveConfirmation,
                                onSkipConfirmation = onSkipConfirmation,
                                onStopClick = onStopClick,
                            )
                        }
                    }

                    1 -> {
                        ActionLogPanel(
                            logs = actionLogs,
                            onClearLogs = onClearLogs,
                            modifier =
                                Modifier.fillMaxSize()
                                    .padding(innerPadding)
                                    .padding(16.dp),
                        )
                    }

                    else -> {
                        PreferencesPanel(
                            preferences = preferences,
                            onCustomInstructionsChange = onCustomInstructionsChange,
                            onActionSpeedChange = onActionSpeedChange,
                            onSpeakStepsAloudChange = onSpeakStepsAloudChange,
                            modifier =
                                Modifier.fillMaxSize()
                                    .padding(innerPadding)
                                    .padding(16.dp),
                        )
                    }
                }
            }
        }
    }
}
