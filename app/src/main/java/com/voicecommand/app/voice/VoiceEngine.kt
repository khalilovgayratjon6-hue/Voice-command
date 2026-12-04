package com.voicecommand.app.voice

import android.content.Context
import android.util.Log
import com.voicecommand.app.core.Connectivity
import com.voicecommand.app.core.Haptics
import com.voicecommand.app.core.SettingsStore
import com.voicecommand.app.core.VoiceSettings
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Runs the loop: wait for wake word or tap, listen, handle, reply. Exactly one session owns the
 * microphone at a time. [scope] must use the main dispatcher.
 */
class VoiceEngine(
    private val context: Context,
    private val settingsStore: SettingsStore,
    private val models: ModelRepository,
    private val scope: CoroutineScope,
    private val handler: CommandHandler,
) {
    private val wakeWord = WakeWordDetector()
    private val speechInput = SpeechInput(context)
    private val speechOutput = SpeechOutput(context)
    private val haptics = Haptics(context)

    private var settings = VoiceSettings()
    private var session: Job? = null

    fun start() {
        scope.launch {
            VoiceBus.requests.collect { restart(activate = it == VoiceRequest.ACTIVATE) }
        }
        scope.launch {
            val installed = models.states
                .map { states -> states.filterValues { it == ModelState.Ready }.keys }
                .distinctUntilChanged()
            combine(settingsStore.settings, installed) { current, ready -> current to ready }
                // AI and blocklist edits are read live and must not interrupt a conversation.
                .distinctUntilChanged { old, new ->
                    old.first.listeningSettings() == new.first.listeningSettings() &&
                        old.second == new.second
                }
                .collect { (current, _) ->
                    settings = current
                    restart(activate = false)
                }
        }
    }

    fun stop() {
        val last = session
        session = null
        if (last == null) {
            release()
        } else {
            last.invokeOnCompletion { release() }
            last.cancel()
        }
        VoiceBus.publish(VoiceState.Off)
    }

    private fun release() {
        speechOutput.shutdown()
        wakeWord.release()
    }

    private fun restart(activate: Boolean) {
        val previous = session
        previous?.cancel()
        session = scope.launch {
            // The old session must finish releasing the microphone before a new one starts.
            withContext(NonCancellable) { previous?.join() }
            ensureActive()
            if (activate) converse()
            while (isActive) {
                waitForWake()
                converse()
            }
        }
    }

    private suspend fun waitForWake() {
        val current = settings
        if (!current.wakeEnabled) idle(null)
        val directory = models.directory(current.wakeLanguage) ?: idle(VoiceIssue.WAKE_MODEL_MISSING)
        var failures = 0
        while (true) {
            try {
                VoiceBus.publish(VoiceState.AwaitingWake)
                wakeWord.awaitWake(directory, current.wakePhrase)
                return
            } catch (e: IOException) {
                Log.w(TAG, "Wake listening interrupted", e)
                failures++
                VoiceBus.publish(VoiceState.Failed(VoiceIssue.MICROPHONE_BUSY))
                delay(minOf(failures * 2_000L, 15_000L))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Wake engine failed", e)
                idle(VoiceIssue.WAKE_ENGINE_FAILED)
            } catch (e: LinkageError) {
                Log.e(TAG, "Wake native library failed to load", e)
                idle(VoiceIssue.WAKE_ENGINE_FAILED)
            }
        }
    }

    /** Parks the session until a tap or a settings change replaces it. */
    private suspend fun idle(issue: VoiceIssue?): Nothing {
        VoiceBus.publish(VoiceState.Idle(issue))
        awaitCancellation()
    }

    private suspend fun converse() {
        val current = settings
        haptics.wake()
        var partial = ""
        VoiceBus.publish(VoiceState.Listening())
        delay(MIC_HANDOFF_MS)
        val result = speechInput.listen(
            language = current.commandLanguage,
            online = Connectivity.isOnline(context),
            onPartial = {
                partial = it
                VoiceBus.publish(VoiceState.Listening(partial))
            },
            onLevel = { VoiceBus.publish(VoiceState.Listening(partial, it)) },
        )
        when (result) {
            is SpeechResult.Heard -> respond(result, current)
            SpeechResult.Silence -> fail(VoiceIssue.NO_SPEECH)
            is SpeechResult.Error -> fail(result.issue)
        }
    }

    private suspend fun respond(heard: SpeechResult.Heard, current: VoiceSettings) {
        haptics.captured()
        VoiceBus.publish(VoiceState.Processing(heard.text))
        val language = heard.detected
            ?: LanguageDetector.detect(heard.text, current.commandLanguage)
        val reply = try {
            handler.handle(heard.text, language)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Command failed", e)
            fail(VoiceIssue.COMMAND_FAILED)
            return
        }
        VoiceBus.record(Exchange(heard.text, reply.text))
        VoiceBus.publish(VoiceState.Speaking(reply.text))
        if (current.spokenReplies && !speechOutput.speak(reply.text, reply.language)) {
            fail(VoiceIssue.VOICE_MISSING)
        }
    }

    private suspend fun fail(issue: VoiceIssue) {
        haptics.error()
        VoiceBus.publish(VoiceState.Failed(issue))
        delay(ERROR_DISPLAY_MS)
    }

    private companion object {
        const val TAG = "VoiceEngine"
        const val MIC_HANDOFF_MS = 150L
        const val ERROR_DISPLAY_MS = 2_500L
    }
}
