package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import com.example.control.AndroidDeviceController
import com.example.control.ControlCapabilitiesStatus
import com.example.control.DeviceController
import com.example.control.ScreenCaptureService
import com.example.control.TabPilotAccessibilityService
import com.example.data.ActionLogDao
import com.example.data.ActionLogEntity
import com.example.data.AssistantPreferences
import com.example.data.AssistantSettingsRepository
import com.example.data.TabPilotDatabase
import com.example.model.ActionSpeed
import com.example.model.AssistantModelClient
import com.example.model.AssistantToolType
import com.example.model.FirebaseAssistantModelClient
import com.example.model.PlannedToolStep
import com.example.model.ScreenObservation
import com.example.safety.SafetyPolicyGuard
import com.example.voice.AndroidVoiceController
import com.example.voice.VoiceController
import com.example.voice.VoiceListeningState
import com.example.voice.VoiceStopPhraseDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Shared coordinator bridging the Main Console ViewModel and the Floating OverlayControlService
 * so typed/voice commands, safety confirmations, Teach Mode highlights, and STOP stay synchronized.
 */
class TabPilotSessionCoordinator(
    private val appContext: Context,
    modelClient: AssistantModelClient,
    private val settingsRepository: AssistantSettingsRepository,
    private val actionLogDao: ActionLogDao,
    deviceController: DeviceController?,
    private val voiceController: VoiceController,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val engine =
        AssistantSessionEngine(
            modelClient = modelClient,
            safetyGuard = SafetyPolicyGuard(),
            actionLogDao = actionLogDao,
            deviceController = deviceController,
        )

    val sessionState: StateFlow<AssistantSessionState> = engine.sessionState
    val voiceState: StateFlow<VoiceListeningState> = voiceController.listeningState

    private val _overlayActive = MutableStateFlow(false)
    val overlayActive: StateFlow<Boolean> = _overlayActive.asStateFlow()

    val capabilitiesStatus: StateFlow<ControlCapabilitiesStatus> =
        combine(
                TabPilotAccessibilityService.isConnectedFlow,
                ScreenCaptureService.isCapturingFlow,
            ) { a11yConnected, capturing ->
                ControlCapabilitiesStatus(
                    accessibilityEnabled = a11yConnected,
                    mediaProjectionActive = capturing,
                    accessibilityScreenshotSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
                    androidSdkInt = Build.VERSION.SDK_INT,
                )
            }
            .stateIn(
                scope = scope,
                started = SharingStarted.Eagerly,
                initialValue =
                    ControlCapabilitiesStatus(
                        accessibilityEnabled = TabPilotAccessibilityService.isConnectedFlow.value,
                        mediaProjectionActive = ScreenCaptureService.isCapturingFlow.value,
                        accessibilityScreenshotSupported =
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
                        androidSdkInt = Build.VERSION.SDK_INT,
                    ),
            )

    val preferences: StateFlow<AssistantPreferences> =
        settingsRepository.preferencesFlow.stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = AssistantPreferences(),
        )

    val actionLogs: Flow<List<ActionLogEntity>> = actionLogDao.observeRecentLogs()

    private val _commandText = MutableStateFlow("")
    val commandText: StateFlow<String> = _commandText.asStateFlow()

    private val _activeTeachHighlight = MutableStateFlow<PlannedToolStep?>(null)
    val activeTeachHighlight: StateFlow<PlannedToolStep?> = _activeTeachHighlight.asStateFlow()

    private val _voiceStatusNotice = MutableStateFlow<String?>(null)
    val voiceStatusNotice: StateFlow<String?> = _voiceStatusNotice.asStateFlow()

    private var activeCommandJob: Job? = null

    init {
        scope.launch {
            ScreenCaptureService.stopRequestedEvents.collect {
                stopImmediately("Stopped from screen capture notification.")
            }
        }
        scope.launch {
            voiceController.finalTranscripts.collect { transcript ->
                handleFinalVoiceTranscript(transcript)
            }
        }
        scope.launch {
            sessionState.collect { state ->
                if (state is AssistantSessionState.StepPlanned &&
                    state.step.tool == AssistantToolType.HIGHLIGHT_TEACH
                ) {
                    _activeTeachHighlight.value = state.step
                } else if (state is AssistantSessionState.Stopped ||
                    state is AssistantSessionState.BlockedBySafety
                ) {
                    _activeTeachHighlight.value = null
                }

                if (preferences.value.speakStepsAloud) {
                    val spokenText =
                        when (state) {
                            is AssistantSessionState.StepPlanned ->
                                state.step.teachHint ?: state.step.summary
                            is AssistantSessionState.AwaitingConfirmation -> state.prompt
                            is AssistantSessionState.BlockedBySafety -> state.reason
                            else -> null
                        }
                    if (!spokenText.isNullOrBlank()) {
                        voiceController.speak(spokenText)
                    }
                }
            }
        }
    }

    fun setOverlayActive(active: Boolean) {
        _overlayActive.value = active
    }

    fun clearTeachHighlight() {
        _activeTeachHighlight.value = null
    }

    fun onCommandTextChanged(text: String) {
        _commandText.value = text
    }

    fun onVoiceButtonPressed() {
        _voiceStatusNotice.value = null
        if (voiceState.value is VoiceListeningState.Listening) {
            voiceController.stopListening()
            return
        }

        val wasRunning =
            activeCommandJob?.isActive == true ||
                sessionState.value is AssistantSessionState.AwaitingConfirmation
        if (wasRunning) {
            activeCommandJob?.cancel()
            activeCommandJob = null
            voiceController.startListening()
            scope.launch { engine.recordRedirect("Interrupted by voice microphone.") }
        } else {
            voiceController.startListening()
        }
    }

    fun onOverlayVoiceButtonPressed(context: Context) {
        _voiceStatusNotice.value = null
        voiceController.stopListening()
        voiceController.stopSpeaking()

        val wasRunning =
            activeCommandJob?.isActive == true ||
                sessionState.value is AssistantSessionState.AwaitingConfirmation
        if (wasRunning) {
            activeCommandJob?.cancel()
            activeCommandJob = null
            scope.launch { engine.recordRedirect("Interrupted by overlay voice microphone.") }
        }
        com.example.voice.VoiceCaptureActivity.launch(context)
    }

    fun submitVoiceTranscript(transcript: String) {
        handleFinalVoiceTranscript(transcript)
    }

    fun onVoicePermissionDenied() {
        _voiceStatusNotice.value =
            "Microphone permission is required for voice commands. You can still type instructions anytime."
    }

    private fun handleFinalVoiceTranscript(transcript: String) {
        if (VoiceStopPhraseDetector.isStopCommand(transcript)) {
            stopImmediately("Stopped by voice command (\"$transcript\").")
            return
        }
        _commandText.value = transcript
        submitCommand(attachedScreenshot = null, fromRedirect = true)
    }

    fun submitCommand(attachedScreenshot: Bitmap?, fromRedirect: Boolean = false) {
        val currentPrefs = preferences.value
        val goal = _commandText.value
        val caps = capabilitiesStatus.value

        _activeTeachHighlight.value = null
        val wasBusy = activeCommandJob?.isActive == true
        activeCommandJob?.cancel()
        activeCommandJob =
            scope.launch {
                if (wasBusy && !fromRedirect) {
                    engine.recordRedirect("Redirected to new command: $goal")
                }
                if (attachedScreenshot == null && caps.canControlScreen) {
                    engine.runLiveSession(
                        goal = goal,
                        customInstructions = currentPrefs.customInstructions,
                        preferTeachMode = currentPrefs.preferTeachMode,
                        actionSpeed = currentPrefs.actionSpeed,
                    )
                } else {
                    val metrics = appContext.resources.displayMetrics
                    val liveBitmap =
                        attachedScreenshot ?: ScreenCaptureService.instance?.captureLatestBitmap()
                    val observation =
                        ScreenObservation(
                            screenshot = liveBitmap,
                            activeAppName =
                                when {
                                    attachedScreenshot != null -> "Attached Tablet Screenshot"
                                    liveBitmap != null -> "Live Tablet Screen (Preview)"
                                    else -> "TabPilot Console"
                                },
                            screenTextSummary =
                                when {
                                    attachedScreenshot != null ->
                                        "User attached a screenshot (${attachedScreenshot.width}x${attachedScreenshot.height}) for visual analysis."
                                    liveBitmap != null ->
                                        "Live screen captured (${liveBitmap.width}x${liveBitmap.height}), Accessibility Service is off (Teach/Preview only)."
                                    else ->
                                        "Accessibility Service is not enabled yet; preview planning only."
                                },
                            screenWidthPx = liveBitmap?.width ?: metrics.widthPixels,
                            screenHeightPx = liveBitmap?.height ?: metrics.heightPixels,
                        )
                    engine.runTypedCommand(
                        goal = goal,
                        customInstructions = currentPrefs.customInstructions,
                        preferTeachMode = currentPrefs.preferTeachMode,
                        actionSpeed = currentPrefs.actionSpeed,
                        observation = observation,
                    )
                }
            }
    }

    fun stopImmediately(reason: String = "Stopped immediately by user.") {
        voiceController.stopListening()
        voiceController.stopSpeaking()
        _activeTeachHighlight.value = null
        activeCommandJob?.cancel()
        activeCommandJob = null
        scope.launch { engine.stopSession(reason) }
    }

    fun approvePendingAction() {
        activeCommandJob?.cancel()
        activeCommandJob =
            scope.launch { engine.approvePendingConfirmation(preferences.value.actionSpeed) }
    }

    fun skipPendingAction() {
        scope.launch { engine.skipPendingConfirmation() }
    }

    fun updateCustomInstructions(instructions: String) {
        scope.launch { settingsRepository.updateCustomInstructions(instructions) }
    }

    fun updateActionSpeed(speed: ActionSpeed) {
        scope.launch { settingsRepository.updateActionSpeed(speed) }
    }

    fun updatePreferTeachMode(preferTeach: Boolean) {
        scope.launch { settingsRepository.updatePreferTeachMode(preferTeach) }
    }

    fun updateSpeakStepsAloud(speak: Boolean) {
        if (!speak) voiceController.stopSpeaking()
        scope.launch { settingsRepository.updateSpeakStepsAloud(speak) }
    }

    fun clearActionLogs() {
        scope.launch(Dispatchers.IO) { actionLogDao.clearAll() }
    }

    companion object {
        @Volatile private var instance: TabPilotSessionCoordinator? = null

        fun getInstance(context: Context): TabPilotSessionCoordinator {
            return instance
                ?: synchronized(this) {
                    instance
                        ?: TabPilotSessionCoordinator(
                                appContext = context.applicationContext,
                                modelClient = FirebaseAssistantModelClient(),
                                settingsRepository =
                                    AssistantSettingsRepository(context.applicationContext),
                                actionLogDao =
                                    TabPilotDatabase.getInstance(context.applicationContext)
                                        .actionLogDao(),
                                deviceController =
                                    AndroidDeviceController(context.applicationContext),
                                voiceController =
                                    AndroidVoiceController(context.applicationContext),
                            )
                            .also { instance = it }
                }
        }
    }
}
