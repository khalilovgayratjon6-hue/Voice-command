package com.voicecommand.app.ui.overlay

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.voicecommand.app.VoiceCommandApp
import com.voicecommand.app.core.OverlayGate
import com.voicecommand.app.security.ConfirmationGate
import com.voicecommand.app.ui.theme.VoiceCommandTheme
import com.voicecommand.app.voice.VoiceBus
import com.voicecommand.app.voice.VoiceState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Shows the floating pill over other apps through an accessibility overlay, so no separate
 * "draw over apps" permission is needed.
 */
class PillController(private val service: AccessibilityService) {

    private enum class Want { SHOW, FADE_OUT, REMOVE_NOW }

    private class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

        fun start() {
            saved.performAttach()
            saved.performRestore(null)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }

        fun destroy() = registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val windows = service.getSystemService(WindowManager::class.java)
    private val visible = mutableStateOf(false)
    private var view: ComposeView? = null
    private var owner: OverlayOwner? = null

    fun start() {
        val settings = (service.application as VoiceCommandApp).settings.settings
        val hidden = combine(
            OverlayGate.appVisible,
            OverlayGate.gesturing,
            ConfirmationGate.active,
        ) { app, touch, confirm -> app || touch || confirm }
        scope.launch {
            combine(VoiceBus.state, hidden, settings.map { it.pillEnabled }) { state, mustHide, enabled ->
                val busy = state is VoiceState.Listening || state is VoiceState.Processing ||
                    state is VoiceState.Speaking || state is VoiceState.Failed
                when {
                    mustHide || !enabled -> Want.REMOVE_NOW
                    busy -> Want.SHOW
                    else -> Want.FADE_OUT
                }
            }.distinctUntilChanged().collectLatest { want ->
                when (want) {
                    Want.SHOW -> attach()
                    Want.REMOVE_NOW -> detach()
                    Want.FADE_OUT -> {
                        visible.value = false
                        delay(FADE_MS)
                        detach()
                    }
                }
            }
        }
    }

    fun stop() {
        scope.cancel()
        detach()
    }

    private fun attach() {
        if (view != null) {
            visible.value = true
            return
        }
        val newOwner = OverlayOwner().apply { start() }
        val pill = ComposeView(service).apply {
            setViewTreeLifecycleOwner(newOwner)
            setViewTreeSavedStateRegistryOwner(newOwner)
            setContent { VoiceCommandTheme { FloatingPill(visible.value) } }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Never takes focus, so the app underneath stays the one being read and typed into.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (8 * service.resources.displayMetrics.density).toInt()
        }
        try {
            windows.addView(pill, params)
        } catch (e: WindowManager.BadTokenException) {
            Log.w(TAG, "Overlay rejected", e)
            newOwner.destroy()
            return
        }
        view = pill
        owner = newOwner
        visible.value = true
    }

    private fun detach() {
        visible.value = false
        val old = view ?: return
        view = null
        try {
            windows.removeViewImmediate(old)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Overlay already gone", e)
        }
        old.disposeComposition()
        owner?.destroy()
        owner = null
    }

    private companion object {
        const val TAG = "PillController"
        const val FADE_MS = 260L
    }
}
