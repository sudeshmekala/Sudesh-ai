package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.control.ControlCapabilitiesStatus
import com.example.control.DeviceController
import com.example.data.ActionLogDao
import com.example.data.ActionLogEntity
import com.example.data.AssistantPreferences
import com.example.data.AssistantSettingsRepository
import com.example.engine.AssistantSessionState
import com.example.engine.TabPilotSessionCoordinator
import com.example.model.ActionSpeed
import com.example.model.AssistantModelClient
import com.example.voice.AndroidVoiceController
import com.example.voice.VoiceController
import com.example.voice.VoiceListeningState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TabPilotViewModel(
    application: Application,
    private val coordinator: TabPilotSessionCoordinator,
    private val ownsCoordinatorLifecycle: Boolean = false,
) : AndroidViewModel(application) {

    constructor(
        application: Application,
        modelClient: AssistantModelClient,
        settingsRepository: AssistantSettingsRepository,
        actionLogDao: ActionLogDao,
        deviceController: DeviceController? = null,
        voiceController: VoiceController = AndroidVoiceController(application),
    ) : this(
        application = application,
        coordinator =
            TabPilotSessionCoordinator(
                appContext = application,
                modelClient = modelClient,
                settingsRepository = settingsRepository,
                actionLogDao = actionLogDao,
                deviceController = deviceController,
                voiceController = voiceController,
            ),
        ownsCoordinatorLifecycle = false,
    )

    val sessionState: StateFlow<AssistantSessionState> = coordinator.sessionState
    val voiceState: StateFlow<VoiceListeningState> = coordinator.voiceState
    val voiceStatusNotice: StateFlow<String?> = coordinator.voiceStatusNotice
    val capabilitiesStatus: StateFlow<ControlCapabilitiesStatus> = coordinator.capabilitiesStatus
    val preferences: StateFlow<AssistantPreferences> = coordinator.preferences
    val commandText: StateFlow<String> = coordinator.commandText
    val overlayActive: StateFlow<Boolean> = coordinator.overlayActive

    val actionLogs: StateFlow<List<ActionLogEntity>> =
        coordinator.actionLogs.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList(),
        )

    private val _attachedScreenshot = MutableStateFlow<Bitmap?>(null)
    val attachedScreenshot: StateFlow<Bitmap?> = _attachedScreenshot.asStateFlow()

    private val _screenshotError = MutableStateFlow<String?>(null)
    val screenshotError: StateFlow<String?> = _screenshotError.asStateFlow()

    fun onCommandTextChanged(text: String) = coordinator.onCommandTextChanged(text)

    fun selectQuickPrompt(prompt: String) = coordinator.onCommandTextChanged(prompt)

    fun onVoiceButtonPressed() = coordinator.onVoiceButtonPressed()

    fun onVoicePermissionDenied() = coordinator.onVoicePermissionDenied()

    fun attachScreenshotFromUri(uri: Uri) {
        viewModelScope.launch {
            _screenshotError.value = null
            try {
                val bitmap =
                    withContext(Dispatchers.IO) {
                        val resolver = getApplication<Application>().contentResolver
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            val source = ImageDecoder.createSource(resolver, uri)
                            ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                            }
                        } else {
                            resolver.openInputStream(uri)?.use { stream ->
                                BitmapFactory.decodeStream(stream)
                            }
                        }
                    }
                if (bitmap != null) {
                    _attachedScreenshot.value = bitmap
                } else {
                    _screenshotError.value = "Could not decode the selected image."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _screenshotError.value = e.localizedMessage ?: "Failed to load screenshot."
            }
        }
    }

    fun clearAttachedScreenshot() {
        _attachedScreenshot.value = null
        _screenshotError.value = null
    }

    fun submitTypedCommand() {
        coordinator.submitCommand(_attachedScreenshot.value)
    }

    fun stopImmediately(reason: String = "Stopped immediately by user.") {
        coordinator.stopImmediately(reason)
    }

    fun approvePendingAction() = coordinator.approvePendingAction()

    fun skipPendingAction() = coordinator.skipPendingAction()

    fun updateCustomInstructions(instructions: String) =
        coordinator.updateCustomInstructions(instructions)

    fun updateActionSpeed(speed: ActionSpeed) = coordinator.updateActionSpeed(speed)

    fun updatePreferTeachMode(preferTeach: Boolean) = coordinator.updatePreferTeachMode(preferTeach)

    fun updateSpeakStepsAloud(speak: Boolean) = coordinator.updateSpeakStepsAloud(speak)

    fun clearActionLogs() = coordinator.clearActionLogs()

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(TabPilotViewModel::class.java)) {
                return TabPilotViewModel(
                    application = application,
                    coordinator = TabPilotSessionCoordinator.getInstance(application),
                    ownsCoordinatorLifecycle = false,
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
