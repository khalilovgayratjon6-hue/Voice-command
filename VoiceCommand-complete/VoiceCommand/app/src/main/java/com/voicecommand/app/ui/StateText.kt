package com.voicecommand.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.voicecommand.app.R
import com.voicecommand.app.core.VoiceSettings
import com.voicecommand.app.voice.StepKind
import com.voicecommand.app.voice.StepNote
import com.voicecommand.app.voice.VoiceIssue
import com.voicecommand.app.voice.VoiceState

@Composable
fun describe(state: VoiceState, settings: VoiceSettings): String = when (state) {
    VoiceState.Off -> stringResource(R.string.state_off)
    is VoiceState.Idle -> state.issue?.let { stringResource(it.message()) }
        ?: stringResource(R.string.state_idle)
    VoiceState.AwaitingWake -> stringResource(R.string.state_awaiting, settings.wakePhrase)
    is VoiceState.Listening -> stringResource(R.string.state_listening)
    is VoiceState.Processing -> stringResource(R.string.state_processing)
    is VoiceState.Speaking -> stringResource(R.string.state_speaking)
    is VoiceState.Failed -> stringResource(state.issue.message())
}

@Composable
fun describe(note: StepNote): String {
    val id = when (note.kind) {
        StepKind.TAP -> R.string.step_tap
        StepKind.HOLD -> R.string.step_hold
        StepKind.TYPE -> R.string.step_type
        StepKind.ENTER -> R.string.step_enter
        StepKind.SCROLL -> R.string.step_scroll
        StepKind.OPEN -> R.string.step_open
        StepKind.BACK -> R.string.step_back
        StepKind.HOME -> R.string.step_home
        StepKind.NOTIFICATIONS -> R.string.step_notifications
    }
    return stringResource(id, note.target)
}

private fun VoiceIssue.message(): Int = when (this) {
    VoiceIssue.WAKE_MODEL_MISSING -> R.string.issue_wake_model_missing
    VoiceIssue.MICROPHONE_BUSY -> R.string.issue_microphone_busy
    VoiceIssue.WAKE_ENGINE_FAILED -> R.string.issue_wake_engine
    VoiceIssue.NO_SPEECH -> R.string.issue_no_speech
    VoiceIssue.NO_PERMISSION -> R.string.issue_no_permission
    VoiceIssue.NETWORK -> R.string.issue_network
    VoiceIssue.LANGUAGE_UNAVAILABLE -> R.string.issue_language
    VoiceIssue.RECOGNIZER_UNAVAILABLE -> R.string.issue_recognizer_missing
    VoiceIssue.RECOGNIZER_BUSY -> R.string.issue_recognizer_busy
    VoiceIssue.RECOGNITION_FAILED -> R.string.issue_recognition
    VoiceIssue.VOICE_MISSING -> R.string.issue_voice_missing
    VoiceIssue.COMMAND_FAILED -> R.string.issue_command
}
