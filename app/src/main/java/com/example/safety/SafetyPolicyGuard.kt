package com.example.safety

import com.example.model.AssistantToolType
import com.example.model.PlannedToolStep
import com.example.model.SafetyCategory
import com.example.model.ScreenObservation

sealed interface SafetyDecision {
    data object Allow : SafetyDecision

    data class RequireConfirmation(
        val category: SafetyCategory,
        val prompt: String,
    ) : SafetyDecision

    data class BlockPassword(val reason: String) : SafetyDecision
}

class SafetyPolicyGuard {

    private val passwordKeywords =
        listOf("password", "passcode", "pin code", "secret key", "cvv", "security code")

    private val deleteKeywords =
        listOf("delete", "remove", "erase", "trash", "uninstall", "clear all", "discard")

    private val sendKeywords =
        listOf("send", "submit", "post", "publish", "reply", "forward", "share message")

    private val purchaseKeywords =
        listOf("buy", "purchase", "pay", "checkout", "place order", "subscribe", "confirm payment")

    private val settingsKeywords =
        listOf(
            "setting",
            "wi-fi",
            "wifi",
            "bluetooth",
            "hotspot",
            "airplane",
            "permission",
            "factory reset",
            "toggle",
            "turn off",
            "turn on",
        )

    fun evaluate(step: PlannedToolStep, observation: ScreenObservation): SafetyDecision {
        // 1. Absolute password protection
        if (step.safetyCategory == SafetyCategory.PASSWORD_BLOCKED) {
            return SafetyDecision.BlockPassword(
                "Password or sensitive credential entry is blocked. Please enter it yourself."
            )
        }

        if (step.tool == AssistantToolType.TYPE_TEXT) {
            val targetAndSummary = "${step.targetLabel} ${step.summary}".lowercase()
            if (observation.targetFieldIsPassword || passwordKeywords.any { it in targetAndSummary }) {
                return SafetyDecision.BlockPassword(
                    "TabPilot never types into password or PIN fields. Please enter it manually."
                )
            }
        }

        // 2. Non-mutating tools don't execute device actions directly unless explicitly asked
        if (step.tool == AssistantToolType.ASK_CONFIRMATION) {
            val cat = if (step.safetyCategory != SafetyCategory.NONE) step.safetyCategory else inferCategory(step)
            val prompt =
                step.confirmationPrompt
                    ?: "Confirm before continuing: ${step.summary}"
            return SafetyDecision.RequireConfirmation(cat, prompt)
        }

        if (
            step.tool == AssistantToolType.DONE ||
                step.tool == AssistantToolType.CANNOT_COMPLETE ||
                step.tool == AssistantToolType.HIGHLIGHT_TEACH
        ) {
            return SafetyDecision.Allow
        }

        // 3. Enforce confirmation on destructive, sending, buying, or settings-changing actions
        val detectedCategory =
            if (step.safetyCategory != SafetyCategory.NONE) {
                step.safetyCategory
            } else {
                inferCategory(step)
            }

        if (detectedCategory != SafetyCategory.NONE) {
            val prompt =
                step.confirmationPrompt
                    ?: buildConfirmationMessage(detectedCategory, step)
            return SafetyDecision.RequireConfirmation(detectedCategory, prompt)
        }

        return SafetyDecision.Allow
    }

    private fun inferCategory(step: PlannedToolStep): SafetyCategory {
        val haystack = "${step.targetLabel} ${step.summary} ${step.textToType.orEmpty()}".lowercase()
        return when {
            deleteKeywords.any { it in haystack } -> SafetyCategory.DELETE
            purchaseKeywords.any { it in haystack } -> SafetyCategory.PURCHASE
            sendKeywords.any { it in haystack } -> SafetyCategory.SEND
            settingsKeywords.any { it in haystack } -> SafetyCategory.SETTINGS
            else -> SafetyCategory.NONE
        }
    }

    private fun buildConfirmationMessage(category: SafetyCategory, step: PlannedToolStep): String {
        val verb =
            when (category) {
                SafetyCategory.DELETE -> "delete or remove items"
                SafetyCategory.SEND -> "send or submit content"
                SafetyCategory.PURCHASE -> "make a purchase or payment"
                SafetyCategory.SETTINGS -> "change a device or app setting"
                SafetyCategory.PASSWORD_BLOCKED -> "access a protected credential"
                SafetyCategory.NONE -> "continue"
            }
        return "TabPilot wants to $verb (${step.targetLabel}). Allow this step?"
    }
}
