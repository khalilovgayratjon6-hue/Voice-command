package com.voicecommand.app.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.voicecommand.app.ui.overlay.PillController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Grants screen access to the agent and hosts the floating pill. */
class VoiceAccessibilityService : AccessibilityService() {

    private var pill: PillController? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        mutableInstance.value = this
        pill?.stop()
        pill = PillController(this).also { it.start() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        release()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        release()
        super.onDestroy()
    }

    private fun release() {
        pill?.stop()
        pill = null
        mutableInstance.value = null
    }

    companion object {
        private val mutableInstance = MutableStateFlow<VoiceAccessibilityService?>(null)

        /** Non-null only while the user has the service enabled and the system has bound it. */
        val instance: StateFlow<VoiceAccessibilityService?> = mutableInstance.asStateFlow()
    }
}
