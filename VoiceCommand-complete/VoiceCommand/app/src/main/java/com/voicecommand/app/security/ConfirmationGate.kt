package com.voicecommand.app.security

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import com.voicecommand.app.agent.ConfirmLevel
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

data class ConfirmationRequest(
    val level: ConfirmLevel,
    val appLabel: String,
    val target: String,
    val pressesEnter: Boolean,
    val draft: String,
    val heading: String,
    /** Replaces the tap or Enter description for actions that are not on screen. */
    val summary: String? = null,
)

/**
 * Blocks a risky action until the user approves it by touch. Voice cannot approve, since anyone
 * nearby could speak. Silence, dismissal and errors all mean no.
 */
object ConfirmationGate {

    private class Pending(val request: ConfirmationRequest) {
        val answer = CompletableDeferred<Boolean>()
    }

    private val pending = ConcurrentHashMap<String, Pending>()
    private val lock = Mutex()
    private val mutableActive = MutableStateFlow(false)

    /** True while a confirmation dialog is wanted on screen. */
    val active: StateFlow<Boolean> = mutableActive.asStateFlow()
    private const val EXTRA_ID = "confirmation_id"
    private const val TIMEOUT_MS = 45_000L

    suspend fun request(context: Context, request: ConfirmationRequest): Boolean = lock.withLock {
        val id = UUID.randomUUID().toString()
        val entry = Pending(request)
        pending[id] = entry
        mutableActive.value = true
        try {
            context.startActivity(
                Intent(context, ConfirmationActivity::class.java)
                    .putExtra(EXTRA_ID, id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK),
            )
            withTimeoutOrNull(TIMEOUT_MS) { entry.answer.await() } == true
        } catch (e: ActivityNotFoundException) {
            false
        } finally {
            pending.remove(id)
            mutableActive.value = false
            // Tells a still-open dialog to close itself.
            entry.answer.complete(false)
        }
    }

    internal fun idFrom(intent: Intent): String? = intent.getStringExtra(EXTRA_ID)

    internal fun find(id: String): ConfirmationRequest? = pending[id]?.request

    internal fun onClosed(id: String, block: () -> Unit) {
        pending[id]?.answer?.invokeOnCompletion { block() }
    }

    internal fun answer(id: String, approved: Boolean) {
        pending[id]?.answer?.complete(approved)
    }
}
