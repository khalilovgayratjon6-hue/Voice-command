package com.voicecommand.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.voicecommand.app.core.OverlayGate
import com.voicecommand.app.ui.AppRoot
import com.voicecommand.app.ui.theme.VoiceCommandTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The interface is always dark, so system bar icons are always light.
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContent { VoiceCommandTheme { AppRoot() } }
    }

    override fun onStart() {
        super.onStart()
        OverlayGate.appVisible.value = true
    }

    override fun onStop() {
        OverlayGate.appVisible.value = false
        super.onStop()
    }
}
