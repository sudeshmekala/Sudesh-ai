package com.example

import com.example.model.AssistantToolType
import com.example.model.PlannedToolStep
import com.example.model.SafetyCategory
import com.example.model.ScreenObservation
import com.example.safety.SafetyDecision
import com.example.safety.SafetyPolicyGuard
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyPolicyGuardTest {

    private val guard = SafetyPolicyGuard()

    @Test
    fun `blocks typing when target field is marked password`() {
        val step =
            PlannedToolStep(
                tool = AssistantToolType.TYPE_TEXT,
                summary = "Type text into field",
                targetLabel = "Login Input",
                textToType = "secret123",
            )
        val decision = guard.evaluate(step, ScreenObservation(targetFieldIsPassword = true))
        assertTrue(decision is SafetyDecision.BlockPassword)
    }

    @Test
    fun `blocks typing when target label indicates password`() {
        val step =
            PlannedToolStep(
                tool = AssistantToolType.TYPE_TEXT,
                summary = "Enter passcode",
                targetLabel = "Password box",
                textToType = "1234",
            )
        val decision = guard.evaluate(step, ScreenObservation())
        assertTrue(decision is SafetyDecision.BlockPassword)
    }

    @Test
    fun `requires confirmation before deleting`() {
        val step =
            PlannedToolStep(
                tool = AssistantToolType.TAP,
                summary = "Tap Delete button",
                targetLabel = "Delete",
                normX = 500,
                normY = 500,
            )
        val decision = guard.evaluate(step, ScreenObservation())
        assertTrue(
            decision is SafetyDecision.RequireConfirmation &&
                decision.category == SafetyCategory.DELETE
        )
    }

    @Test
    fun `requires confirmation before sending or buying or changing settings`() {
        val sendStep =
            PlannedToolStep(
                tool = AssistantToolType.TAP,
                summary = "Tap Send message",
                targetLabel = "Send",
            )
        val buyStep =
            PlannedToolStep(
                tool = AssistantToolType.TAP,
                summary = "Confirm payment",
                targetLabel = "Buy now",
            )
        val settingsStep =
            PlannedToolStep(
                tool = AssistantToolType.TAP,
                summary = "Toggle Wi-Fi setting",
                targetLabel = "Wi-Fi switch",
            )

        assertTrue(
            (guard.evaluate(sendStep, ScreenObservation()) as? SafetyDecision.RequireConfirmation)
                ?.category == SafetyCategory.SEND
        )
        assertTrue(
            (guard.evaluate(buyStep, ScreenObservation()) as? SafetyDecision.RequireConfirmation)
                ?.category == SafetyCategory.PURCHASE
        )
        assertTrue(
            (guard.evaluate(settingsStep, ScreenObservation())
                    as? SafetyDecision.RequireConfirmation)
                ?.category == SafetyCategory.SETTINGS
        )
    }

    @Test
    fun `allows teach highlight and normal navigation tap`() {
        val teachStep =
            PlannedToolStep(
                tool = AssistantToolType.HIGHLIGHT_TEACH,
                summary = "Highlight the Search icon",
                targetLabel = "Search",
                normX = 800,
                normY = 120,
                teachTitle = "Tap Search",
                teachHint = "Look at the top-right magnifying glass.",
            )
        val safeTap =
            PlannedToolStep(
                tool = AssistantToolType.TAP,
                summary = "Open Calculator app",
                targetLabel = "Calculator",
                normX = 300,
                normY = 400,
            )

        assertTrue(guard.evaluate(teachStep, ScreenObservation()) is SafetyDecision.Allow)
        assertTrue(guard.evaluate(safeTap, ScreenObservation()) is SafetyDecision.Allow)
    }
}
