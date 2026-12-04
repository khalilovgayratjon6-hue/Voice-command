package com.voicecommand.app.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.voicecommand.app.core.AppLanguage
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

sealed interface SpeechResult {
    data class Heard(val text: String, val detected: AppLanguage?) : SpeechResult
    data object Silence : SpeechResult
    data class Error(val issue: VoiceIssue) : SpeechResult
}

/** One-shot wrapper around Android's SpeechRecognizer. A fresh instance per command avoids "busy". */
class SpeechInput(private val context: Context) {

    suspend fun listen(
        language: AppLanguage,
        online: Boolean,
        onPartial: (String) -> Unit,
        onLevel: (Float) -> Unit,
    ): SpeechResult = withContext(Dispatchers.Main.immediate) {
        val recognizer = create(online)
            ?: return@withContext SpeechResult.Error(VoiceIssue.RECOGNIZER_UNAVAILABLE)
        try {
            withTimeoutOrNull(TIMEOUT_MS) {
                suspendCancellableCoroutine<SpeechResult> { continuation ->
                    recognizer.setRecognitionListener(Listener(continuation, onPartial, onLevel))
                    recognizer.startListening(request(language, online))
                }
            } ?: SpeechResult.Silence
        } finally {
            try {
                recognizer.cancel()
                recognizer.destroy()
            } catch (e: IllegalArgumentException) {
                // Some vendor recognizers unbind themselves first.
                Log.w(TAG, "Recognizer already released", e)
            }
        }
    }

    private fun create(online: Boolean): SpeechRecognizer? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !online &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        ) {
            return SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return null
        return SpeechRecognizer.createSpeechRecognizer(context)
    }

    private fun request(language: AppLanguage, online: Boolean): Intent {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.tag)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, !online)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Recognizers that support it follow a mid-sentence switch between the three languages.
            val allowed = ArrayList(AppLanguage.entries.map { it.tag })
            intent.putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
                .putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
                .putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES, allowed)
                .putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, allowed)
        }
        return intent
    }

    private class Listener(
        private val continuation: CancellableContinuation<SpeechResult>,
        private val onPartial: (String) -> Unit,
        private val onLevel: (Float) -> Unit,
    ) : RecognitionListener {

        private var detected: AppLanguage? = null
        private var lastPartial = ""

        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onRmsChanged(rmsdB: Float) {
            if (continuation.isActive) onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults.bestMatch() ?: return
            if (continuation.isActive) {
                lastPartial = text
                onPartial(text)
            }
        }

        override fun onLanguageDetection(results: Bundle) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                detected = AppLanguage.fromTag(results.getString(SpeechRecognizer.DETECTED_LANGUAGE))
            }
        }

        override fun onResults(results: Bundle?) {
            val text = results.bestMatch() ?: lastPartial
            finish(if (text.isBlank()) SpeechResult.Silence else SpeechResult.Heard(text, detected))
        }

        override fun onError(error: Int) {
            finish(
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SpeechResult.Silence
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        SpeechResult.Error(VoiceIssue.NO_PERMISSION)
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                    SpeechRecognizer.ERROR_SERVER -> SpeechResult.Error(VoiceIssue.NETWORK)
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                        SpeechResult.Error(VoiceIssue.RECOGNIZER_BUSY)
                    ERROR_LANGUAGE_NOT_SUPPORTED,
                    ERROR_LANGUAGE_UNAVAILABLE ->
                        SpeechResult.Error(VoiceIssue.LANGUAGE_UNAVAILABLE)
                    else -> {
                        Log.w(TAG, "Recognition error $error")
                        SpeechResult.Error(VoiceIssue.RECOGNITION_FAILED)
                    }
                },
            )
        }

        private fun finish(result: SpeechResult) {
            if (continuation.isActive) continuation.resume(result)
        }

        private fun Bundle?.bestMatch(): String? =
            this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.takeIf { it.isNotBlank() }
    }

    private companion object {
        const val TAG = "SpeechInput"
        const val TIMEOUT_MS = 30_000L

        // Values of SpeechRecognizer constants added in API 31; compared as plain ints on older phones.
        const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
        const val ERROR_LANGUAGE_UNAVAILABLE = 13
    }
}
