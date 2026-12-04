package com.voicecommand.app.core

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.voiceDataStore by preferencesDataStore(name = "voice_settings")

class SettingsStore(context: Context) {

    private val store = context.applicationContext.voiceDataStore

    val settings: Flow<VoiceSettings> = store.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { it.toSettings() }

    suspend fun update(transform: (VoiceSettings) -> VoiceSettings) {
        store.edit { preferences -> preferences.write(transform(preferences.toSettings())) }
    }

    private fun Preferences.toSettings(): VoiceSettings {
        val defaults = VoiceSettings()
        return VoiceSettings(
            commandLanguage = AppLanguage.fromTag(this[COMMAND_LANGUAGE]) ?: defaults.commandLanguage,
            wakeLanguage = AppLanguage.fromTag(this[WAKE_LANGUAGE]) ?: defaults.wakeLanguage,
            wakeEnabled = this[WAKE_ENABLED] ?: defaults.wakeEnabled,
            spokenReplies = this[SPOKEN_REPLIES] ?: defaults.spokenReplies,
            blockedApps = this[BLOCKED_APPS] ?: defaults.blockedApps,
            cloudEnabled = this[CLOUD_ENABLED] ?: defaults.cloudEnabled,
            provider = LlmProvider.entries.firstOrNull { it.name == this[PROVIDER] } ?: defaults.provider,
            geminiModel = this[GEMINI_MODEL] ?: defaults.geminiModel,
            groqModel = this[GROQ_MODEL] ?: defaults.groqModel,
            pillEnabled = this[PILL_ENABLED] ?: defaults.pillEnabled,
        )
    }

    private fun MutablePreferences.write(value: VoiceSettings) {
        this[COMMAND_LANGUAGE] = value.commandLanguage.tag
        this[WAKE_LANGUAGE] = value.wakeLanguage.tag
        this[WAKE_ENABLED] = value.wakeEnabled
        this[SPOKEN_REPLIES] = value.spokenReplies
        this[BLOCKED_APPS] = value.blockedApps
        this[CLOUD_ENABLED] = value.cloudEnabled
        this[PROVIDER] = value.provider.name
        this[GEMINI_MODEL] = value.geminiModel
        this[GROQ_MODEL] = value.groqModel
        this[PILL_ENABLED] = value.pillEnabled
    }

    private companion object {
        val COMMAND_LANGUAGE = stringPreferencesKey("command_language")
        val WAKE_LANGUAGE = stringPreferencesKey("wake_language")
        val WAKE_ENABLED = booleanPreferencesKey("wake_enabled")
        val SPOKEN_REPLIES = booleanPreferencesKey("spoken_replies")
        val BLOCKED_APPS = stringSetPreferencesKey("blocked_apps")
        val CLOUD_ENABLED = booleanPreferencesKey("cloud_enabled")
        val PROVIDER = stringPreferencesKey("llm_provider")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val GROQ_MODEL = stringPreferencesKey("groq_model")
        val PILL_ENABLED = booleanPreferencesKey("pill_enabled")
    }
}
