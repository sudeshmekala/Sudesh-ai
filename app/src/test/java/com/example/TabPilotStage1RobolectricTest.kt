package com.example

import android.app.Application
import android.content.Context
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1024dp-h640dp")
class TabPilotStage1RobolectricTest {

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
    fun `typed command plans teach highlight and logs action`() {
        val fakeClient = FakeModelClient { goal, _, _, _, _ ->
            ModelPlanResult.Success(
                step =
                    PlannedToolStep(
                        tool = AssistantToolType.HIGHLIGHT_TEACH,
                        summary = "Point to hotspot toggle for: $goal",
                        targetLabel = "Hotspot tile",
                        normX = 640,
                        normY = 220,
                        teachTitle = "Tap Hotspot",
                        teachHint = "Tap the glowing ring to open Hotspot options.",
                    ),
                modelUsed = "fake-vision-model",
            )
        }
        val viewModel = TabPilotViewModel(app, fakeClient, settingsRepo, actionLogDao)

        composeTestRule.setContent { TabPilotTheme { TabPilotApp(viewModel = viewModel) } }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("command_input").performScrollTo().performTextInput("Show me hotspot")
        composeTestRule.onNodeWithTag("run_command_button").performScrollTo().performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithText("Tap Hotspot").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("Tap Hotspot").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("stop_button").assertIsDisplayed()

        val logs = runBlocking { actionLogDao.observeRecentLogs().first() }
        assertEquals(1, logs.size)
        assertEquals("highlight_teach", logs.first().toolName)
        assertEquals("SAFE", logs.first().safetyStatus)
    }

    @Test
    fun `sensitive delete step asks confirmation before proceeding`() {
        val fakeClient = FakeModelClient { _, _, _, _, _ ->
            ModelPlanResult.Success(
                step =
                    PlannedToolStep(
                        tool = AssistantToolType.TAP,
                        summary = "Delete selected downloads",
                        targetLabel = "Delete button",
                        safetyCategory = SafetyCategory.DELETE,
                        confirmationPrompt = "Delete all old downloads?",
                    ),
                modelUsed = "fake-vision-model",
            )
        }
        val viewModel = TabPilotViewModel(app, fakeClient, settingsRepo, actionLogDao)

        composeTestRule.setContent { TabPilotTheme { TabPilotApp(viewModel = viewModel) } }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("command_input").performScrollTo().performTextInput("Delete old downloads")
        composeTestRule.onNodeWithTag("run_command_button").performScrollTo().performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule
                .onAllNodesWithTag("confirm_allow_button")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule.onNodeWithTag("confirm_allow_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("confirm_allow_button").performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            runBlocking { actionLogDao.observeRecentLogs().first().size >= 2 }
        }

        val logs = runBlocking { actionLogDao.observeRecentLogs().first() }
        assertTrue(logs.any { it.safetyStatus == "CONFIRM_DELETE" })
        assertTrue(logs.any { it.safetyStatus == "USER_APPROVED_DELETE" })
    }

    @Test
    fun `password typing is blocked and stop button logs stop`() {
        val fakeClient = FakeModelClient { _, _, _, _, _ ->
            ModelPlanResult.Success(
                step =
                    PlannedToolStep(
                        tool = AssistantToolType.TYPE_TEXT,
                        summary = "Type user password",
                        targetLabel = "Password field",
                        textToType = "123456",
                    ),
                modelUsed = "fake-vision-model",
            )
        }
        val viewModel = TabPilotViewModel(app, fakeClient, settingsRepo, actionLogDao)

        composeTestRule.setContent { TabPilotTheme { TabPilotApp(viewModel = viewModel) } }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("command_input").performScrollTo().performTextInput("Enter password")
        composeTestRule.onNodeWithTag("run_command_button").performScrollTo().performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule
                .onAllNodesWithText("Protected Action Blocked")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule
            .onNodeWithText("Protected Action Blocked")
            .performScrollTo()
            .assertIsDisplayed()

        composeTestRule.onNodeWithTag("stop_button").performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            runBlocking {
                actionLogDao.observeRecentLogs().first().any { it.safetyStatus == "USER_STOP" }
            }
        }

        val logs = runBlocking { actionLogDao.observeRecentLogs().first() }
        assertTrue(logs.any { it.safetyStatus == "BLOCKED_PASSWORD" })
        assertTrue(logs.any { it.safetyStatus == "USER_STOP" })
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
