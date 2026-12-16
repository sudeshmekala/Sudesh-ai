package com.example.voice

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.engine.TabPilotSessionCoordinator
import com.example.security.ensureReleaseAppCheckInstalled
import com.example.ui.theme.CoralStop
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.SlateCanvas
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceBorder
import com.example.ui.theme.TabPilotTheme
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

/**
 * Translucent foreground Activity that captures voice commands reliably even when triggered
 * from the floating overlay over another app (satisfying Android 11+ foreground mic rules)
 * and falls back to RecognizerIntent when direct SpeechRecognizer is unavailable.
 */
class VoiceCaptureActivity : ComponentActivity() {

    companion object {
        fun launch(context: Context) {
            val intent =
                Intent(context, VoiceCaptureActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                }
            context.startActivity(intent)
        }
    }

    private var speechRecognizer: SpeechRecognizer? = null
    private var statusMessage by mutableStateOf("Starting microphone…")
    private var partialWords by mutableStateOf("")
    private var errorText by mutableStateOf<String?>(null)
    private var isListening by mutableStateOf(false)
    private var launchSystemSpeechIntent: ((Intent) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ensureReleaseAppCheckInstalled(applicationContext)
        setContent {
            val micPermissionLauncher =
                rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                    granted ->
                    if (granted) {
                        beginRecognition()
                    } else {
                        TabPilotSessionCoordinator.getInstance(applicationContext)
                            .onVoicePermissionDenied()
                        finishAndReturn()
                    }
                }

            val systemSpeechLauncher =
                rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                    result ->
                    if (result.resultCode == Activity.RESULT_OK) {
                        val spoken =
                            result.data
                                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                                ?.firstOrNull()
                                ?.trim()
                                .orEmpty()
                        if (spoken.isNotEmpty()) {
                            deliverTranscript(spoken)
                            return@rememberLauncherForActivityResult
                        }
                    }
                    errorText = "No speech captured. Tap Try Again or Close."
                    isListening = false
                }

            launchSystemSpeechIntent = { intent -> systemSpeechLauncher.launch(intent) }

            LaunchedEffect(Unit) {
                if (
                    ContextCompat.checkSelfPermission(
                        this@VoiceCaptureActivity,
                        Manifest.permission.RECORD_AUDIO,
                    ) == PackageManager.PERMISSION_GRANTED
                ) {
                    beginRecognition()
                } else {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }

            TabPilotTheme {
                Box(
                    modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = SlateSurface,
                        border = BorderStroke(1.5.dp, if (errorText != null) CoralStop else CyanElectric),
                        shadowElevation = 16.dp,
                        modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = CyanContainer,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Mic,
                                        contentDescription = null,
                                        tint = CyanElectric,
                                        modifier = Modifier.padding(10.dp).size(24.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isListening) "Listening…" else "Voice Command",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary,
                                    )
                                    Text(
                                        text =
                                            errorText
                                                ?: if (partialWords.isNotBlank()) "\"$partialWords\""
                                                else statusMessage,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (errorText != null) CoralStop else TextSecondary,
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (errorText != null || !isListening) {
                                    Button(
                                        onClick = { beginRecognition() },
                                        colors =
                                            ButtonDefaults.buttonColors(
                                                containerColor = CyanElectric,
                                                contentColor = SlateCanvas,
                                            ),
                                        modifier =
                                            Modifier.weight(1f)
                                                .minimumInteractiveComponentSize()
                                                .testTag("voice_retry_button"),
                                    ) {
                                        Text("Try Again")
                                    }
                                    OutlinedButton(
                                        onClick = { launchSystemSpeechDialog() },
                                        modifier =
                                            Modifier.weight(1f)
                                                .minimumInteractiveComponentSize()
                                                .testTag("voice_system_dialog_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.RecordVoiceOver,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("System Mic")
                                    }
                                }
                                OutlinedButton(
                                    onClick = { finishAndReturn() },
                                    border = BorderStroke(1.dp, SlateSurfaceBorder),
                                    modifier =
                                        Modifier.minimumInteractiveComponentSize()
                                            .testTag("voice_cancel_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Cancel voice input",
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Cancel")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        launchSystemSpeechIntent = null
        destroyRecognizer()
        super.onDestroy()
    }

    private fun beginRecognition() {
        errorText = null
        partialWords = ""
        destroyRecognizer()

        val recognizer = createSupportedRecognizer()
        if (recognizer == null) {
            launchSystemSpeechDialog()
            return
        }

        recognizer.setRecognitionListener(
            object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                    statusMessage = "Speak now — say a command or \"Stop\""
                }

                override fun onBeginningOfSpeech() {}

                override fun onRmsChanged(rmsdB: Float) {}

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    statusMessage = "Processing speech…"
                }

                override fun onError(error: Int) {
                    isListening = false
                    if (
                        error == SpeechRecognizer.ERROR_CLIENT ||
                            error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
                    ) {
                        launchSystemSpeechDialog()
                        return
                    }
                    errorText =
                        when (error) {
                            SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error."
                            SpeechRecognizer.ERROR_NETWORK,
                            SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                "Network error during speech recognition. Try System Mic."
                            SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Tap Try Again."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard. Tap Try Again."
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                                "Speech recognizer busy. Tap Try Again."
                            else -> "Speech error ($error). Try System Mic."
                        }
                }

                override fun onResults(results: Bundle?) {
                    isListening = false
                    val best =
                        results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                    if (best.isNotEmpty()) {
                        deliverTranscript(best)
                    } else {
                        errorText = "Didn't catch any words. Tap Try Again."
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial =
                        partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                    if (partial.isNotEmpty()) {
                        partialWords = partial
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            }
        )

        val intent =
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                )
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            }

        speechRecognizer = recognizer
        isListening = true
        statusMessage = "Listening…"
        try {
            recognizer.startListening(intent)
        } catch (_: Exception) {
            launchSystemSpeechDialog()
        }
    }

    private fun createSupportedRecognizer(): SpeechRecognizer? =
        when {
            SpeechRecognizer.isRecognitionAvailable(this) ->
                SpeechRecognizer.createSpeechRecognizer(this)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(this) ->
                SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            else -> null
        }

    private fun launchSystemSpeechDialog() {
        destroyRecognizer()
        val intent =
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak a command for TabPilot")
            }
        try {
            val launcher =
                launchSystemSpeechIntent
                    ?: error("Voice launcher unavailable")
            launcher(intent)
        } catch (_: Exception) {
            errorText = "No speech recognition service is installed on this tablet."
            isListening = false
        }
    }

    private fun deliverTranscript(transcript: String) {
        TabPilotSessionCoordinator.getInstance(applicationContext).submitVoiceTranscript(transcript)
        finishAndReturn()
    }

    private fun finishAndReturn() {
        finish()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun destroyRecognizer() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
    }
}
