package com.example

import android.app.Application
import android.content.Context
import android.text.InputType
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.control.ActionExecutionResult
import com.example.control.CoordinateMapper
import com.example.control.DeviceController
import com.example.data.ActionLogDao
import com.example.data.AssistantSettingsRepository
import com.example.data.TabPilotDatabase
import com.example.engine.AssistantSessionEngine
import com.example.engine.AssistantSessionState
import com.example.model.ActionSpeed
import com.example.model.AssistantModelClient
import com.example.model.AssistantToolType
import com.example.model.ModelPlanResult
import com.example.model.PlannedToolStep
import com.example.model.SafetyCategory
import com.example.model.ScreenObservation
import com.example.safety.SafetyPolicyGuard
import com.example.ui.TabPilotApp
import com.example.ui.TabPilotViewModel
import com.example.ui.theme.TabPilotTheme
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
class Stage2ControlTest {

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
    fun `coordinate mapper scales and clamps normalized points accurately`() {
        val center = CoordinateMapper.toPixelPoint(500, 250, 1200, 2000)
        assertEquals(600f, center.x, 1f)
        assertEquals(500f, center.y, 1f)

        val clamped = CoordinateMapper.toPixelPoint(1500, -50, 1200, 2000)
        assertEquals(1199f, clamped.x, 1f)
        assertEquals(1f, clamped.y, 1f)
    }

    @Test
    fun `password input type detection catches password and pin fields only`() {
        assertTrue(
            CoordinateMapper.isPasswordInputType(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            )
        )
        assertTrue(
            CoordinateMapper.isPasswordInputType(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            )
        )
        assertTrue(
            CoordinateMapper.isPasswordInputType(
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            )
        )
        assertFalse(
            CoordinateMapper.isPasswordInputType(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            )
        )
    }

    @Test
    fun `live control loop executes multi step plan and stops on done`() = runBlocking {
        var stepCall = 0
        val executedTools = mutableListOf<AssistantToolType>()

        val fakeModel =
            object : AssistantModelClient {
                override suspend fun planNextStep(
                    goal: String,
                    customInstructions: String,
                    preferTeachMode: Boolean,
                    observation: ScreenObservation,
                    recentSteps: List<String>,
                ): ModelPlanResult {
                    stepCall += 1
                    return when (stepCall) {
                        1 ->
                            ModelPlanResult.Success(
                                PlannedToolStep(
                                    tool = AssistantToolType.OPEN_APP,
                                    summary = "Open Calculator",
                                    targetLabel = "Calculator",
                                    appName = "Calculator",
                                ),
                                modelUsed = "fake-vision",
                            )
                        2 ->
                            ModelPlanResult.Success(
                                PlannedToolStep(
                                    tool = AssistantToolType.TAP,
                                    summary = "Tap digit 7",
                                    targetLabel = "7",
                                    normX = 250,
                                    normY = 550,
                                ),
                                modelUsed = "fake-vision",
                            )
                        else ->
                            ModelPlanResult.Success(
                                PlannedToolStep(
                                    tool = AssistantToolType.DONE,
                                    summary = "Calculator is open and 7 was tapped.",
                                    targetLabel = "Done",
                                ),
                                modelUsed = "fake-vision",
                            )
                    }
                }
            }

        val fakeController =
            object : DeviceController {
                override suspend fun captureCurrentObservation(): ScreenObservation =
                    ScreenObservation(
                        activeAppName = "com.android.calculator2",
                        screenTextSummary = "[7] (250,550) {tap}",
                        screenWidthPx = 1200,
                        screenHeightPx = 2000,
                    )

                override suspend fun executeStep(
                    step: PlannedToolStep,
                    screenWidthPx: Int,
                    screenHeightPx: Int,
                ): ActionExecutionResult {
                    executedTools.add(step.tool)
                    return ActionExecutionResult.Success("Executed ${step.tool.wireName}")
                }
            }

        val engine =
            AssistantSessionEngine(
                modelClient = fakeModel,
                safetyGuard = SafetyPolicyGuard(),
                actionLogDao = actionLogDao,
                deviceController = fakeController,
            )

        engine.runLiveSession(
            goal = "Open Calculator and tap 7",
            customInstructions = "",
            preferTeachMode = false,
            actionSpeed = ActionSpeed.FAST,
        )

        assertEquals(listOf(AssistantToolType.OPEN_APP, AssistantToolType.TAP), executedTools)
        val finalState = engine.sessionState.value as AssistantSessionState.StepPlanned
        assertEquals(AssistantToolType.DONE, finalState.step.tool)

        val logs = actionLogDao.observeRecentLogs().first()
        assertEquals(3, logs.size)
        assertTrue(logs.any { it.executionStatus == "Completed" })
    }

    @Test
    fun `live control loop pauses for confirmation and resumes after approval`() = runBlocking {
        var stepCall = 0
        val executedLabels = mutableListOf<String>()

        val fakeModel =
            object : AssistantModelClient {
                override suspend fun planNextStep(
                    goal: String,
                    customInstructions: String,
                    preferTeachMode: Boolean,
                    observation: ScreenObservation,
                    recentSteps: List<String>,
                ): ModelPlanResult {
                    stepCall += 1
                    return if (stepCall == 1) {
                        ModelPlanResult.Success(
                            PlannedToolStep(
                                tool = AssistantToolType.TAP,
                                summary = "Turn off Wi-Fi in Settings",
                                targetLabel = "Wi-Fi switch",
                                normX = 800,
                                normY = 300,
                                safetyCategory = SafetyCategory.SETTINGS,
                                confirmationPrompt = "Turn off Wi-Fi?",
                            ),
                            modelUsed = "fake-vision",
                        )
                    } else {
                        ModelPlanResult.Success(
                            PlannedToolStep(
                                tool = AssistantToolType.DONE,
                                summary = "Wi-Fi toggled after your approval.",
                                targetLabel = "Done",
                            ),
                            modelUsed = "fake-vision",
                        )
                    }
                }
            }

        val fakeController =
            object : DeviceController {
                override suspend fun captureCurrentObservation(): ScreenObservation =
                    ScreenObservation(activeAppName = "com.android.settings")

                override suspend fun executeStep(
                    step: PlannedToolStep,
                    screenWidthPx: Int,
                    screenHeightPx: Int,
                ): ActionExecutionResult {
                    executedLabels.add(step.targetLabel)
                    return ActionExecutionResult.Success("Toggled ${step.targetLabel}")
                }
            }

        val engine =
            AssistantSessionEngine(
                modelClient = fakeModel,
                safetyGuard = SafetyPolicyGuard(),
                actionLogDao = actionLogDao,
                deviceController = fakeController,
            )

        engine.runLiveSession(
            goal = "Turn off Wi-Fi",
            customInstructions = "",
            preferTeachMode = false,
            actionSpeed = ActionSpeed.FAST,
        )

        assertTrue(engine.sessionState.value is AssistantSessionState.AwaitingConfirmation)
        assertTrue(executedLabels.isEmpty())

        engine.approvePendingConfirmation(ActionSpeed.FAST)

        assertEquals(listOf("Wi-Fi switch"), executedLabels)
        val finalState = engine.sessionState.value as AssistantSessionState.StepPlanned
        assertEquals(AssistantToolType.DONE, finalState.step.tool)
    }

    @Test
    fun `stage 2 setup card and controls render on tablet screen`() {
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
                            summary = "Preview ready",
                            targetLabel = "Screen",
                        ),
                        modelUsed = "fake",
                    )
            }
        val viewModel = TabPilotViewModel(app, fakeModel, settingsRepo, actionLogDao, null)

        composeTestRule.setContent { TabPilotTheme { TabPilotApp(viewModel = viewModel) } }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("device_setup_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("enable_accessibility_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("start_capture_button").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("command_input").performScrollTo().performTextInput("Test Stage 2")
        composeTestRule.onNodeWithTag("run_command_button").performScrollTo().performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithText("Preview ready").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("session_result_card").performScrollTo().assertIsDisplayed()
    }
}
