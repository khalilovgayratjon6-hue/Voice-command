package com.voicecommand.app.service

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.voicecommand.app.MainActivity
import com.voicecommand.app.R
import com.voicecommand.app.VoiceCommandApp
import com.voicecommand.app.agent.AppCatalog
import com.voicecommand.app.agent.ScreenAgent
import com.voicecommand.app.agent.ScreenCommandHandler
import com.voicecommand.app.core.Connectivity
import com.voicecommand.app.llm.BrainCommandHandler
import com.voicecommand.app.llm.OkHttpPost
import com.voicecommand.app.routines.AndroidRoutineDevice
import com.voicecommand.app.routines.RoutineCommandHandler
import com.voicecommand.app.routines.RoutineRunner
import com.voicecommand.app.voice.VoiceBus
import com.voicecommand.app.voice.VoiceEngine
import com.voicecommand.app.voice.VoiceRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

/**
 * Keeps microphone access alive and hosts the voice engine. Android 14+ only allows a microphone
 * service to be started while the app is visible, so it is never started from boot.
 */
class AssistantForegroundService : Service() {

    private var scope: CoroutineScope? = null
    private var engine: VoiceEngine? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == ACTION_STOP || !hasMicrophonePermission(this)) {
            shutdown()
            return START_NOT_STICKY
        }
        // Re-declaring the microphone type from the background can be refused, so promote only once.
        if (engine == null && !promote()) {
            shutdown()
            return START_NOT_STICKY
        }
        if (intent.action == ACTION_LISTEN) VoiceBus.send(VoiceRequest.ACTIVATE)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopEngine()
        super.onDestroy()
    }

    private fun promote(): Boolean {
        try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
        } catch (e: SecurityException) {
            Log.e(TAG, "Microphone service rejected", e)
            return false
        } catch (e: IllegalStateException) {
            Log.e(TAG, "Microphone service not allowed from the current state", e)
            return false
        }
        val app = application as VoiceCommandApp
        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = engineScope
        val catalog = AppCatalog(applicationContext)
        val blocked: suspend () -> Set<String> = { app.settings.settings.first().blockedApps }
        val agent = ScreenAgent(applicationContext, catalog, blocked)
        val brain = BrainCommandHandler(
            offline = ScreenCommandHandler(agent, catalog),
            screen = agent,
            apps = catalog,
            http = OkHttpPost(),
            settings = { app.settings.settings.first() },
            apiKey = app.secrets::read,
            online = { Connectivity.isOnline(applicationContext) },
        )
        val device = AndroidRoutineDevice(applicationContext, catalog, blocked)
        val handler = RoutineCommandHandler(
            routines = app.routines::all,
            runner = RoutineRunner(device, agent, catalog, brain),
            next = brain,
        )
        engine = VoiceEngine(this, app.settings, app.models, engineScope, handler)
            .also { it.start() }
        mutableRunning.value = true
        return true
    }

    private fun stopEngine() {
        engine?.stop()
        engine = null
        scope?.cancel()
        scope = null
        mutableRunning.value = false
    }

    private fun shutdown() {
        stopEngine()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, AssistantForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val listen = PendingIntent.getService(
            this,
            2,
            Intent(this, AssistantForegroundService::class.java).setAction(ACTION_LISTEN),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, VoiceCommandApp.CHANNEL_ASSISTANT)
            .setSmallIcon(R.drawable.ic_stat_voice)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setContentIntent(openApp)
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(R.string.notification_talk), listen)
            .addAction(0, getString(R.string.notification_stop), stop)
            .build()
    }

    companion object {
        private const val TAG = "AssistantService"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_STOP = "com.voicecommand.app.action.STOP"
        private const val ACTION_LISTEN = "com.voicecommand.app.action.LISTEN"

        private val mutableRunning = MutableStateFlow(false)
        val running: StateFlow<Boolean> = mutableRunning.asStateFlow()

        fun hasMicrophonePermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

        /** Call only from a visible activity. Returns false if the microphone is not granted. */
        fun start(context: Context): Boolean {
            if (!hasMicrophonePermission(context)) return false
            ContextCompat.startForegroundService(
                context,
                Intent(context, AssistantForegroundService::class.java),
            )
            return true
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AssistantForegroundService::class.java))
        }
    }
}
