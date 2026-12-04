package com.voicecommand.app.voice

enum class VoiceIssue {
    WAKE_MODEL_MISSING,
    MICROPHONE_BUSY,
    WAKE_ENGINE_FAILED,
    NO_SPEECH,
    NO_PERMISSION,
    NETWORK,
    LANGUAGE_UNAVAILABLE,
    RECOGNIZER_UNAVAILABLE,
    RECOGNIZER_BUSY,
    RECOGNITION_FAILED,
    VOICE_MISSING,
    COMMAND_FAILED,
}

sealed interface VoiceState {
    /** Service not running. */
    data object Off : VoiceState

    /** Running, tap to talk only. [issue] explains why the wake word is unavailable. */
    data class Idle(val issue: VoiceIssue? = null) : VoiceState

    data object AwaitingWake : VoiceState

    /** [level] is the live microphone loudness from 0 to 1, for the voice animation. */
    data class Listening(val partial: String = "", val level: Float = 0f) : VoiceState

    data class Processing(val command: String) : VoiceState

    data class Speaking(val reply: String) : VoiceState

    data class Failed(val issue: VoiceIssue) : VoiceState
}
