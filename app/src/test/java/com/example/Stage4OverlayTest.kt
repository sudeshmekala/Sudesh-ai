package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ActionLogDao
import com.example.data.AssistantSettingsRepository
import com.example.data.TabPilotDatabase
import com.example.engine.AssistantSessionState
import com.example.model.AssistantModelClient
import com.example.model.AssistantToolType
import com.example.model.ModelPlanResult
import com.example.model.PlannedToolStep
import com.example.model.SafetyCategory
import com.example.model.ScreenObservation
import com.example.overlay.FloatingControlPanel
import com.example.overlay.FloatingOverlayBubble
import com.example.overlay.TeachOverlayCanvas
import com.example.overlay.TeachOverlayGeometry
import com.example.ui.TabPilotApp
import com.example.ui.TabPilotViewModel
import com.example.ui.theme.TabPilotTheme
import com.example.voice.VoiceListeningState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1024dp-h640dp")
class Stage4OverlayTest {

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
    fun `teach overlay geometry maps coordinates and flips label above bottom targets`() {
        val topStep =
            PlannedToolStep(
                tool = AssistantToolType.HIGHLIGHT_TEACH,
                summary = "Tap Search",
                targetLabel = "Search",
                normX = 250,
                normY = 200,
                teachTitle = "Tap Search",
                teachHint = "Tap here to search.",
            )
        val topSpec = TeachOverlayGeometry.computeHighlight(topStep, 1200, 2000)
        assertNotNull(topSpec)
        assertEquals(300f, topSpec!!.centerX, 1f)
        assertEquals(400f, topSpec.centerY, 1f)
        assertFalse(topSpec.placeLabelAbove)

        val bottomSwipe =
            PlannedToolStep(
                tool = AssistantToolType.HIGHLIGHT_TEACH,
                summary = "Swipe up",
                targetLabel = "Feed",
                normX = 500,
                normY = 850,
                endNormX = 500,
                endNormY = 300,
                teachTitle = "Scroll up",
                teachHint = "Drag upward to see more.",
            )
        val bottomSpec = TeachOverlayGeometry.computeHighlight(bottomSwipe, 1200, 2000)
        assertNotNull(bottomSpec)
        assertTrue(bottomSpec!!.placeLabelAbove)
        assertEquals(600f, bottomSpec.endY!!, 1f)
    }

    @Test
    fun `floating panel renders stop, confirmation actions, teach clear, and input`() {
        var stopClicks = 0
        var allowClicks = 0
        var clearClicks = 0
        var submitClicks = 0
        var typed = ""

        val teachStep =
            PlannedToolStep(
                tool = AssistantToolType.HIGHLIGHT_TEACH,
                summary = "Tap Hotspot",
                targetLabel = "Hotspot",
                normX = 500,
                normY = 300,
                teachTitle = "Tap Hotspot",
                teachHint = "Look at the glowing ring.",
            )

        composeTestRule.setContent {
            TabPilotTheme {
                FloatingControlPanel(
                    commandText = typed,
                    sessionState =
                        AssistantSessionState.AwaitingConfirmation(
                            goal = "Turn off Wi-Fi",
                            stepNumber = 1,
                            step = teachStep,
                            category = SafetyCategory.SETTINGS,
                            prompt = "Allow changing Wi-Fi?",
                            modelUsed = "fake",
                            isLiveSession = true,
                        ),
                    voiceState = VoiceListeningState.Idle,
                    preferTeachMode = true,
                    activeTeachHighlight = teachStep,
                    onCommandTextChanged = { typed = it },
                    onToggleTeachMode = {},
                    onVoiceClick = {},
                    onSubmitClick = { submitClicks += 1 },
                    onStopClick = { stopClicks += 1 },
                    onApproveConfirmation = { allowClicks += 1 },
                    onSkipConfirmation = {},
                    onClearHighlight = { clearClicks += 1 },
                    onMinimize = {},
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("overlay_stop_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("overlay_confirm_allow_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("overlay_clear_highlight_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("overlay_command_input").performTextInput("Open Clock")
        composeTestRule.onNodeWithTag("overlay_run_button").performClick()

        assertEquals(1, stopClicks)
        assertEquals(1, allowClicks)
        assertEquals(1, clearClicks)
        assertEquals(1, submitClicks)
        assertEquals("Open Clock", typed)
    }

    @Test
    fun `teach overlay canvas and floating bubble render cleanly`() {
        var tapped = false
        val step =
            PlannedToolStep(
                tool = AssistantToolType.HIGHLIGHT_TEACH,
                summary = "Tap Settings",
                targetLabel = "Settings",
                normX = 600,
                normY = 400,
                teachTitle = "Open Settings",
                teachHint = "Tap the gear icon inside the ring.",
            )

        composeTestRule.setContent {
            TabPilotTheme {
                TeachOverlayCanvas(step = step)
                FloatingOverlayBubble(
                    isBusy = false,
                    hasTeachHighlight = true,
                    onTap = { tapped = true },
                    onDragDelta = { _, _ -> },
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("teach_overlay_canvas").assertIsDisplayed()
        composeTestRule.onNodeWithText("Open Settings").assertIsDisplayed()
        composeTestRule.onNodeWithTag("floating_overlay_bubble").assertIsDisplayed().performClick()
        assertTrue(tapped)
    }

    @Test
    fun `main app displays overlay status pill and toggle button`() {
        val fakeModel =
            object : AssistantModelClient {
                override suspend fun planNextStep(
                    goal: String,
                    customInstructions: String,
                    preferTeachMode: Boolean,
                    observation: ScreenObservation,
                    recentSteps: List<String>,
                ): ModelPlanResult =
                    ModelPlanResult.Success(
                        PlannedToolStep(
                            tool = AssistantToolType.DONE,
                            summary = "Done",
                            targetLabel = "Screen",
                        ),
                        modelUsed = "fake",
                    )
            }
        val viewModel = TabPilotViewModel(app, fakeModel, settingsRepo, actionLogDao)

        composeTestRule.setContent { TabPilotTheme { TabPilotApp(viewModel = viewModel) } }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("overlay_status_pill").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("toggle_overlay_button").performScrollTo().assertIsDisplayed()
    }
}
