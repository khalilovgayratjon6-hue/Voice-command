package com.voicecommand.app.core

import kotlinx.coroutines.flow.MutableStateFlow

/** Reasons the floating pill must get out of the way. */
object OverlayGate {
    /** The app itself is on screen and already shows the orb. */
    val appVisible = MutableStateFlow(false)

    /** A synthetic touch is in flight and must not land on the pill. */
    val gesturing = MutableStateFlow(false)
}
