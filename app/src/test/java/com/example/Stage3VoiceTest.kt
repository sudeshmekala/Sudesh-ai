package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ActionLogDao
import com.example.data.AssistantSettingsRepository
import com.example.data.TabPilotDatabase
import com.example.model.AssistantModelClient
import com.example.model.AssistantToolType
import com.example.model.ModelPlanResult
import com.example.model.PlannedToolStep
import com.example.model.SafetyCategory
import com.example.model.ScreenObservation
import com.example.ui.TabPilotApp
import com.example.ui.TabPilotViewModel
import com.example.ui.theme.TabPilotTheme
import com.example.voice.VoiceController
import com.example.voice.VoiceListeningState
import com.example.voice.VoiceStopPhraseDetector
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1024dp-h640dp")
class Stage3VoiceTest {

    @get:Rule val composeTestRule = createComposeRule()

    private lateinit var database: TabPilotDatabase
    private lateinit var actionLogDao: ActionLogDao
    private lateinit var settingsRepo: AssistantSettingsRepository
    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        database =
            Room.inMemoryDatabaseBuilder(app, TabPilotDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        actionLogDao = database.actionLogDao()
        settingsRepo = AssistantSettingsRepository(app as Context)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `voice stop phrase detector matches stop words accurately`() {
        assertTrue(VoiceStopPhraseDetector.isStopCommand("stop"))
        assertTrue(VoiceStopPhraseDetector.isStopCommand("Stop!"))
        assertTrue(VoiceStopPhraseDetector.isStopCommand("  Stop TabPilot "))
        assertTrue(VoiceStopPhraseDetector.isStopCommand("cancel"))
        assertFalse(VoiceStopPhraseDetector.isStopCommand("open stop motion app"))
    }

    @Test
    fun `voice transcript plans step and speaks aloud when enabled`() {
        val fakeVoice = FakeVoiceController()
        val fakeModel =
            FakeModelClient { goal, _, _, _, _ ->
                ModelPlanResult.Success(
                    PlannedToolStep(
                        tool = AssistantToolType.HIGHLIGHT_TEACH,
                        summary = "Pointing to Settings for: $goal",
                        targetLabel = "Settings",
                        teachTitle = "Voice Planned Step",
                        teachHint = "Tap the Settings icon.",
                    ),
                    modelUsed = "fake-vision",
                )
            }

        val viewModel =
            TabPilotViewModel(app, fakeModel, settingsRepo, actionLogDao, null, fakeVoice)
        runBlocking { settingsRepo.updateSpeakStepsAloud(true) }

        composeTestRule.setContent { TabPilotTheme { TabPilotApp(viewModel = viewModel) } }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("voice_mic_button").performScrollTo().assertIsDisplayed()

        fakeVoice.emitTranscript("Show me Settings")

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule
                .onAllNodesWithText("Voice Planned Step")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule.onNodeWithText("Voice Planned Step").performScrollTo().assertIsDisplayed()
        assertTrue(fakeVoice.spokenMessages.any { it.contains("Tap the Settings icon.") })
    }

    @Test
    fun `voice stop command halts pending confirmation and logs stop`() {
        val fakeVoice = FakeVoiceController()
        val fakeModel =
            FakeModelClient { _, _, _, _, _ ->
                ModelPlanResult.Success(
                    PlannedToolStep(
                        tool = AssistantToolType.TAP,
                        summary = "Delete file",
                        targetLabel = "Delete",
                        safetyCategory = SafetyCategory.DELETE,
                        confirmationPrompt = "Delete this file?",
                    ),
                    modelUsed = "fake-vision",
                )
            }

        val viewModel =
            TabPilotViewModel(app, fakeModel, settingsRepo, actionLogDao, null, fakeVoice)

        composeTestRule.setContent { TabPilotTheme { TabPilotApp(viewModel = viewModel) } }
        composeTestRule.waitForIdle()

        fakeVoice.emitTranscript("Delete old file")

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule
                .onAllNodesWithText("Delete this file?")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }

        fakeVoice.emitTranscript("Stop")

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            runBlocking {
                actionLogDao.observeRecentLogs().first().any { it.safetyStatus == "USER_STOP" }
            }
        }
        val logs = runBlocking { actionLogDao.observeRecentLogs().first() }
        assertTrue(logs.any { it.safetyStatus == "USER_STOP" })
    }

    @Test
    fun `pressing voice mic during confirmation interrupts and redirects`() {
        val fakeVoice = FakeVoiceController()
        val fakeModel =
            FakeModelClient { goal, _, _, _, _ ->
                if (goal.contains("Delete")) {
                    ModelPlanResult.Success(
                        PlannedToolStep(
                            tool = AssistantToolType.TAP,
                            summary = "Delete file",
                            targetLabel = "Delete",
                            safetyCategory = SafetyCategory.DELETE,
                            confirmationPrompt = "Delete this?",
                        ),
                        modelUsed = "fake-vision",
                    )
                } else {
                    ModelPlanResult.Success(
                        PlannedToolStep(
                            tool = AssistantToolType.DONE,
                            summary = "Opened Clock instead.",
                            targetLabel = "Clock",
                        ),
                        modelUsed = "fake-vision",
                    )
                }
            }

        val viewModel =
            TabPilotViewModel(app, fakeModel, settingsRepo, actionLogDao, null, fakeVoice)

        composeTestRule.setContent { TabPilotTheme { TabPilotApp(viewModel = viewModel) } }
        composeTestRule.waitForIdle()

        fakeVoice.emitTranscript("Delete file")
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithText("Delete this?").fetchSemanticsNodes().isNotEmpty()
        }

        viewModel.onVoiceButtonPressed()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            runBlocking {
                actionLogDao.observeRecentLogs().first().any { it.safetyStatus == "USER_REDIRECT" }
            }
        }
        assertTrue(fakeVoice.listeningState.value is VoiceListeningState.Listening)

        fakeVoice.emitTranscript("Open Clock")
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule
                .onAllNodesWithText("Opened Clock instead.")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        assertEquals("Open Clock", viewModel.commandText.value)
    }

    private class FakeVoiceController : VoiceController {
        private val _listeningState =
            MutableStateFlow<VoiceListeningState>(VoiceListeningState.Idle)
        override val listeningState: StateFlow<VoiceListeningState> = _listeningState.asStateFlow()

        private val _finalTranscripts = MutableSharedFlow<String>(extraBufferCapacity = 4)
        override val finalTranscripts: SharedFlow<String> = _finalTranscripts.asSharedFlow()

        val spokenMessages = mutableListOf<String>()

        override fun startListening() {
            _listeningState.value = VoiceListeningState.Listening("")
        }

        override fun stopListening() {
            _listeningState.value = VoiceListeningState.Idle
        }

        override fun speak(text: String) {
            spokenMessages.add(text)
        }

        override fun stopSpeaking() {}

        override fun release() {}

        fun emitTranscript(text: String) {
            _listeningState.value = VoiceListeningState.Idle
            _finalTranscripts.tryEmit(text)
        }
    }

    private class FakeModelClient(
        private val responder:
            suspend (String, String, Boolean, ScreenObservation, List<String>) -> ModelPlanResult
    ) : AssistantModelClient {
        override suspend fun planNextStep(
            goal: String,
            customInstructions: String,
            preferTeachMode: Boolean,
            observation: ScreenObservation,
            recentSteps: List<String>,
        ): ModelPlanResult =
            responder(goal, customInstructions, preferTeachMode, observation, recentSteps)
    }
}
