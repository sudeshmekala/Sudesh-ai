package com.example.model

import android.graphics.Bitmap

enum class ActionSpeed(val label: String, val stepDelayMs: Long, val description: String) {
    SLOW("Slow", 1200L, "1.2s pause between steps — easiest to watch and interrupt"),
    NORMAL("Normal", 450L, "0.45s pause between steps — responsive balanced pace"),
    FAST("Fast", 150L, "0.15s pause between steps — rapid navigation"),
}

enum class AssistantToolType(val wireName: String) {
    TAP("tap"),
    DOUBLE_TAP("double_tap"),
    LONG_PRESS("long_press"),
    TYPE_TEXT("type_text"),
    SWIPE("swipe"),
    SCROLL("scroll"),
    BACK("back"),
    HOME("home"),
    RECENTS("recents"),
    CLEAR_RECENTS("clear_recents"),
    NOTIFICATIONS("notifications"),
    QUICK_SETTINGS("quick_settings"),
    OPEN_APP("open_app"),
    HIGHLIGHT_TEACH("highlight_teach"),
    ASK_CONFIRMATION("ask_confirmation"),
    DONE("done"),
    CANNOT_COMPLETE("cannot_complete");

    companion object {
        fun fromWireName(value: String): AssistantToolType =
            entries.firstOrNull { it.wireName.equals(value.trim(), ignoreCase = true) }
                ?: CANNOT_COMPLETE
    }
}

enum class SafetyCategory(val wireName: String) {
    NONE("none"),
    DELETE("delete"),
    SEND("send"),
    PURCHASE("purchase"),
    SETTINGS("settings"),
    PASSWORD_BLOCKED("password_blocked");

    companion object {
        fun fromWireName(value: String): SafetyCategory =
            entries.firstOrNull { it.wireName.equals(value.trim(), ignoreCase = true) } ?: NONE
    }
}

data class ScreenObservation(
    val screenshot: Bitmap? = null,
    val activeAppName: String = "TabPilot Console",
    val screenTextSummary: String = "",
    val screenWidthPx: Int = 1200,
    val screenHeightPx: Int = 2000,
    val targetFieldIsPassword: Boolean = false,
    val installedApps: List<String> = emptyList(),
)

data class PlannedToolStep(
    val tool: AssistantToolType,
    val summary: String,
    val targetLabel: String,
    val normX: Int? = null,
    val normY: Int? = null,
    val endNormX: Int? = null,
    val endNormY: Int? = null,
    val textToType: String? = null,
    val pressEnter: Boolean = false,
    val appName: String? = null,
    val teachTitle: String? = null,
    val teachHint: String? = null,
    val safetyCategory: SafetyCategory = SafetyCategory.NONE,
    val confirmationPrompt: String? = null,
    val reasoning: String = "",
)
