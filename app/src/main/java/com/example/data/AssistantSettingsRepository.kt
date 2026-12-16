package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ActionSpeed
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.tabPilotDataStore: DataStore<Preferences> by preferencesDataStore(name = "tabpilot_settings")

data class AssistantPreferences(
    val customInstructions: String = "",
    val actionSpeed: ActionSpeed = ActionSpeed.NORMAL,
    val preferTeachMode: Boolean = false,
    val speakStepsAloud: Boolean = false,
)

class AssistantSettingsRepository(private val dataStore: DataStore<Preferences>) {

    constructor(context: Context) : this(context.applicationContext.tabPilotDataStore)

    private object Keys {
        val CUSTOM_INSTRUCTIONS = stringPreferencesKey("custom_instructions")
        val ACTION_SPEED = stringPreferencesKey("action_speed")
        val PREFER_TEACH_MODE = booleanPreferencesKey("prefer_teach_mode")
        val SPEAK_STEPS_ALOUD = booleanPreferencesKey("speak_steps_aloud")
    }

    val preferencesFlow: Flow<AssistantPreferences> =
        dataStore.data.map { prefs ->
            val speedName = prefs[Keys.ACTION_SPEED] ?: ActionSpeed.NORMAL.name
            val speed = ActionSpeed.entries.firstOrNull { it.name == speedName } ?: ActionSpeed.NORMAL
            AssistantPreferences(
                customInstructions = prefs[Keys.CUSTOM_INSTRUCTIONS].orEmpty(),
                actionSpeed = speed,
                preferTeachMode = prefs[Keys.PREFER_TEACH_MODE] ?: false,
                speakStepsAloud = prefs[Keys.SPEAK_STEPS_ALOUD] ?: false,
            )
        }

    suspend fun updateCustomInstructions(instructions: String) {
        dataStore.edit { it[Keys.CUSTOM_INSTRUCTIONS] = instructions }
    }

    suspend fun updateActionSpeed(speed: ActionSpeed) {
        dataStore.edit { it[Keys.ACTION_SPEED] = speed.name }
    }

    suspend fun updatePreferTeachMode(preferTeach: Boolean) {
        dataStore.edit { it[Keys.PREFER_TEACH_MODE] = preferTeach }
    }

    suspend fun updateSpeakStepsAloud(speak: Boolean) {
        dataStore.edit { it[Keys.SPEAK_STEPS_ALOUD] = speak }
    }
}
