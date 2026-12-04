package com.voicecommand.app.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.voicecommand.app.core.AppLanguage
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Spoken replies through the phone's own TextToSpeech engine. */
class SpeechOutput(context: Context) {

    private val ready = CompletableDeferred<Boolean>()
    private val pending = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val engine = TextToSpeech(context.applicationContext) { status ->
        ready.complete(status == TextToSpeech.SUCCESS)
    }

    init {
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = complete(utteranceId, true)

            @Deprecated("Required by the platform base class")
            override fun onError(utteranceId: String?) = complete(utteranceId, false)

            override fun onError(utteranceId: String?, errorCode: Int) = complete(utteranceId, false)
            override fun onStop(utteranceId: String?, interrupted: Boolean) =
                complete(utteranceId, false)
        })
    }

    /** Returns false when no voice is installed for [language]. Cancelling stops the speech. */
    suspend fun speak(text: String, language: AppLanguage): Boolean {
        if (withTimeoutOrNull(INIT_TIMEOUT_MS) { ready.await() } != true) return false
        if (engine.setLanguage(Locale.forLanguageTag(language.tag)) < TextToSpeech.LANG_AVAILABLE) {
            return false
        }
        engine.setAudioAttributes(attributes)
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes)
            .build()
        audio?.requestAudioFocus(focus)
        var completed = false
        try {
            for (chunk in SpeechChunker.split(text, TextToSpeech.getMaxSpeechInputLength())) {
                if (!speakChunk(chunk)) return false
            }
            completed = true
            return true
        } finally {
            if (!completed) engine.stop()
            pending.clear()
            audio?.abandonAudioFocusRequest(focus)
        }
    }

    fun shutdown() {
        engine.stop()
        engine.shutdown()
    }

    private suspend fun speakChunk(chunk: String): Boolean {
        val id = UUID.randomUUID().toString()
        val done = CompletableDeferred<Boolean>()
        pending[id] = done
        if (engine.speak(chunk, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) {
            return false
        }
        // Guards against engines that never report completion.
        return withTimeoutOrNull(10_000L + chunk.length * 200L) { done.await() } == true
    }

    private fun complete(id: String?, success: Boolean) {
        if (id != null) pending.remove(id)?.complete(success)
    }

    private companion object {
        const val INIT_TIMEOUT_MS = 8_000L
    }
}
