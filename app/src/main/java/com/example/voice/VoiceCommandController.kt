package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "VoiceCommandController"

sealed interface VoiceListeningState {
    data object Idle : VoiceListeningState

    data class Listening(val partialTranscript: String = "") : VoiceListeningState

    data class Error(val message: String) : VoiceListeningState
}

interface VoiceController {
    val listeningState: StateFlow<VoiceListeningState>
    val finalTranscripts: SharedFlow<String>

    fun startListening()

    fun stopListening()

    fun speak(text: String)

    fun stopSpeaking()

    fun release()
}

object VoiceStopPhraseDetector {
    private val stopPhrases =
        setOf("stop", "cancel", "halt", "abort", "stop tabpilot", "stop assistant", "wait stop")

    fun isStopCommand(transcript: String): Boolean {
        val normalized = transcript.trim().lowercase().replace(Regex("[^a-z\\s]"), "").trim()
        return normalized in stopPhrases
    }
}

class AndroidVoiceController(private val context: Context) : VoiceController {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _listeningState = MutableStateFlow<VoiceListeningState>(VoiceListeningState.Idle)
    override val listeningState: StateFlow<VoiceListeningState> = _listeningState.asStateFlow()

    private val _finalTranscripts = MutableSharedFlow<String>(extraBufferCapacity = 4)
    override val finalTranscripts: SharedFlow<String> = _finalTranscripts.asSharedFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false

    init {
        try {
            textToSpeech =
                TextToSpeech(appContext) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        textToSpeech?.language = Locale.getDefault()
                        ttsReady = true
                    }
                }
        } catch (e: Exception) {
            Log.w(TAG, "TextToSpeech init unavailable", e)
        }
    }

    override fun startListening() {
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                _listeningState.value =
                    VoiceListeningState.Error(
                        "On-device speech recognition is not available on this tablet."
                    )
                return@post
            }

            stopSpeaking()
            destroyRecognizerLocked()

            val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
            recognizer.setRecognitionListener(
                object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _listeningState.value = VoiceListeningState.Listening("")
                    }

                    override fun onBeginningOfSpeech() {}

                    override fun onRmsChanged(rmsdB: Float) {}

                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {}

                    override fun onError(error: Int) {
                        val message =
                            when (error) {
                                SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error."
                                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                                    "Microphone permission is required."
                                SpeechRecognizer.ERROR_NETWORK,
                                SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                    "Speech recognition network error."
                                SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Try again."
                                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard."
                                else -> "Speech recognition error ($error)."
                            }
                        _listeningState.value = VoiceListeningState.Error(message)
                    }

                    override fun onResults(results: Bundle?) {
                        val matches =
                            results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val best = matches?.firstOrNull()?.trim().orEmpty()
                        _listeningState.value = VoiceListeningState.Idle
                        if (best.isNotEmpty()) {
                            _finalTranscripts.tryEmit(best)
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
                            _listeningState.value = VoiceListeningState.Listening(partial)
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
            _listeningState.value = VoiceListeningState.Listening("")
            recognizer.startListening(intent)
        }
    }

    override fun stopListening() {
        mainHandler.post {
            try {
                speechRecognizer?.stopListening()
            } catch (_: Exception) {
            }
            _listeningState.value = VoiceListeningState.Idle
        }
    }

    override fun speak(text: String) {
        if (!ttsReady || text.isBlank()) return
        textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "tabpilot_step_tts")
    }

    override fun stopSpeaking() {
        textToSpeech?.stop()
    }

    override fun release() {
        mainHandler.post { destroyRecognizerLocked() }
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
    }

    private fun destroyRecognizerLocked() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
    }
}
