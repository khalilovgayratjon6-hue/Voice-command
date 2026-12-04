package com.voicecommand.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.voicecommand.app.core.SecretStore
import com.voicecommand.app.core.SettingsStore
import com.voicecommand.app.routines.RoutineRepository
import com.voicecommand.app.voice.ModelRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class VoiceCommandApp : Application() {

    /** Outlives screens, so a model download survives leaving the app. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings: SettingsStore by lazy { SettingsStore(this) }
    val secrets: SecretStore by lazy { SecretStore(this) }
    val routines: RoutineRepository by lazy { RoutineRepository(this) }
    val models: ModelRepository by lazy { ModelRepository(this, appScope) }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ASSISTANT,
            getString(R.string.channel_assistant_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.channel_assistant_description)
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ASSISTANT = "assistant_status"
    }
}
