package com.voicecommand.app.voice

import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService

/** Offline wake-word spotting. Audio never leaves the phone while waiting. */
class WakeWordDetector {

    private var model: Model? = null
    private var modelPath: String? = null

    /**
     * Suspends until [phrase] is heard. The microphone is fully released before this returns or is
     * cancelled, so the system speech recognizer can take it over. Call on the main dispatcher.
     */
    suspend fun awaitWake(directory: File, phrase: String) {
        val loaded = load(directory)
        val recognizer = Recognizer(loaded, SAMPLE_RATE, WakePhrase.grammar(phrase))
        try {
            val service = SpeechService(recognizer, SAMPLE_RATE)
            try {
                listenFor(service, phrase)
            } finally {
                service.stop()
                service.shutdown()
            }
        } finally {
            recognizer.close()
        }
    }

    fun release() {
        model?.close()
        model = null
        modelPath = null
    }

    private suspend fun load(directory: File): Model {
        model?.let { if (modelPath == directory.absolutePath) return it }
        release()
        withContext(Dispatchers.IO) {
            LibVosk.setLogLevel(LogLevel.WARNINGS)
            model = Model(directory.absolutePath)
            modelPath = directory.absolutePath
        }
        return model ?: throw IOException("Wake model did not load")
    }

    private suspend fun listenFor(service: SpeechService, phrase: String) {
        suspendCancellableCoroutine<Unit> { continuation ->
            val listener = object : RecognitionListener {
                private var partialHits = 0

                override fun onPartialResult(hypothesis: String?) {
                    // Two consecutive hits filter out most one-off false alarms.
                    partialHits = if (heard(hypothesis, "partial")) partialHits + 1 else 0
                    if (partialHits >= 2) detected()
                }

                override fun onResult(hypothesis: String?) {
                    if (heard(hypothesis, "text")) detected()
                }

                override fun onFinalResult(hypothesis: String?) = Unit

                override fun onError(exception: Exception?) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(IOException("Wake engine error", exception))
                    }
                }

                override fun onTimeout() = Unit

                private fun heard(json: String?, key: String): Boolean {
                    if (json == null) return false
                    return try {
                        WakePhrase.matches(JSONObject(json).optString(key), phrase)
                    } catch (e: JSONException) {
                        false
                    }
                }

                private fun detected() {
                    if (continuation.isActive) continuation.resume(Unit)
                }
            }
            if (!service.startListening(listener)) {
                continuation.resumeWithException(IOException("Wake listener already running"))
            }
        }
    }

    private companion object {
        const val SAMPLE_RATE = 16_000f
    }
}
