package com.voicecommand.app.voice

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class VoiceRequest { ACTIVATE, CANCEL }

data class Exchange(val command: String, val reply: String)

enum class StepKind { TAP, HOLD, TYPE, ENTER, SCROLL, OPEN, BACK, HOME, NOTIFICATIONS }

/** What the agent is doing right now, for the live status. [target] may be empty. */
data class StepNote(val kind: StepKind, val target: String = "")

/** In-process link between the service and any surface: activity, notification, floating pill. */
object VoiceBus {
    private val mutableState = MutableStateFlow<VoiceState>(VoiceState.Off)
    val state: StateFlow<VoiceState> = mutableState.asStateFlow()

    private val mutableExchange = MutableStateFlow<Exchange?>(null)
    val lastExchange: StateFlow<Exchange?> = mutableExchange.asStateFlow()

    private val mutableStep = MutableStateFlow<StepNote?>(null)
    val step: StateFlow<StepNote?> = mutableStep.asStateFlow()

    internal fun note(note: StepNote?) {
        mutableStep.value = note
    }

    private val mutableRequests = MutableSharedFlow<VoiceRequest>(extraBufferCapacity = 4)
    val requests: SharedFlow<VoiceRequest> = mutableRequests.asSharedFlow()

    /** Dropped silently when the service is not running. */
    fun send(request: VoiceRequest) {
        mutableRequests.tryEmit(request)
    }

    internal fun publish(state: VoiceState) {
        if (state !is VoiceState.Processing) mutableStep.value = null
        mutableState.value = state
    }

    internal fun record(exchange: Exchange) {
        mutableExchange.value = exchange
    }
}
