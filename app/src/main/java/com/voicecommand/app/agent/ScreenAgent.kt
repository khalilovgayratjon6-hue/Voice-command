package com.voicecommand.app.agent

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Context
import com.voicecommand.app.security.ConfirmationGate
import com.voicecommand.app.security.ConfirmationRequest
import com.voicecommand.app.service.VoiceAccessibilityService
import com.voicecommand.app.voice.StepKind
import com.voicecommand.app.voice.StepNote
import com.voicecommand.app.voice.VoiceBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The only path from a command to the screen. Every call re-reads the live screen, applies
 * [SafetyPolicy] and, where required, waits for the user's confirmation.
 */
class ScreenAgent(
    private val context: Context,
    private val catalog: AppCatalog,
    private val userBlocked: suspend () -> Set<String>,
) : ScreenPort {
    private val lock = Mutex()
    private var last: Capture? = null

    private sealed interface Reading {
        class Ok(val capture: Capture) : Reading
        class No(val observation: Observation) : Reading
    }

    override suspend fun observe(): Observation = lock.withLock {
        withContext(Dispatchers.Main.immediate) {
            val service = VoiceAccessibilityService.instance.value
                ?: return@withContext Observation.ServiceOff
            when (val reading = read(service, policy())) {
                is Reading.Ok -> {
                    last = reading.capture
                    Observation.Screen(reading.capture.snapshot)
                }
                is Reading.No -> {
                    last = null
                    reading.observation
                }
            }
        }
    }

    override suspend fun perform(action: AgentAction): ActionResult = lock.withLock {
        withContext(Dispatchers.Main.immediate) {
            val service = VoiceAccessibilityService.instance.value
                ?: return@withContext ActionResult.ServiceOff
            if (isLocked()) return@withContext ActionResult.Blocked(BlockReason.DEVICE_LOCKED)
            // Names only what is on screen; typed text is never echoed into the status.
            VoiceBus.note(describeStep(action))
            val policy = policy()
            val executor = ActionExecutor(service)
            val result = when (action) {
                AgentAction.Back -> outcome(executor.global(AccessibilityService.GLOBAL_ACTION_BACK))
                AgentAction.Home -> outcome(executor.global(AccessibilityService.GLOBAL_ACTION_HOME))
                AgentAction.Notifications ->
                    outcome(executor.global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS))
                is AgentAction.OpenApp -> {
                    val reason = policy.appBlock(action.packageName, action.label)
                    if (reason != null) ActionResult.Blocked(reason)
                    else outcome(executor.open(action.packageName))
                }
                is AgentAction.Scroll -> scroll(service, policy, executor, action)
                is AgentAction.OnNode -> onNode(service, policy, executor, action)
            }
            if (result == ActionResult.Done) {
                // The screen has moved on; ids from before are no longer trustworthy.
                last = null
                delay(SETTLE_MS)
            }
            result
        }
    }

    private fun describeStep(action: AgentAction): StepNote {
        fun label(id: Int) = last?.snapshot?.node(id)?.label.orEmpty().take(40)
        return when (action) {
            is AgentAction.Tap -> StepNote(StepKind.TAP, label(action.nodeId))
            is AgentAction.LongPress -> StepNote(StepKind.HOLD, label(action.nodeId))
            is AgentAction.TypeText -> StepNote(StepKind.TYPE)
            is AgentAction.PressEnter -> StepNote(StepKind.ENTER)
            is AgentAction.Scroll -> StepNote(StepKind.SCROLL)
            is AgentAction.OpenApp -> StepNote(StepKind.OPEN, action.label)
            AgentAction.Back -> StepNote(StepKind.BACK)
            AgentAction.Home -> StepNote(StepKind.HOME)
            AgentAction.Notifications -> StepNote(StepKind.NOTIFICATIONS)
        }
    }

    private suspend fun scroll(
        service: AccessibilityService,
        policy: SafetyPolicy,
        executor: ActionExecutor,
        action: AgentAction.Scroll,
    ): ActionResult = when (val reading = read(service, policy)) {
        is Reading.No -> reading.observation.asResult()
        is Reading.Ok -> {
            val screen = reading.capture.snapshot
            val reason = policy.screenBlock(screen)
            when {
                screen.packageName == context.packageName -> ActionResult.Blocked(BlockReason.OWN_APP)
                reason != null -> ActionResult.Blocked(reason)
                else -> outcome(executor.scroll(action.down, reading.capture))
            }
        }
    }

    private suspend fun onNode(
        service: AccessibilityService,
        policy: SafetyPolicy,
        executor: ActionExecutor,
        action: AgentAction.OnNode,
    ): ActionResult {
        val seen = last?.snapshot ?: return ActionResult.ScreenChanged
        val wanted = seen.node(action.nodeId) ?: return ActionResult.ScreenChanged
        var reading = read(service, policy)
        var capture = (reading as? Reading.Ok)?.capture
            ?: return (reading as Reading.No).observation.asResult()
        if (capture.snapshot.packageName != seen.packageName) return ActionResult.ScreenChanged
        var target = capture.snapshot.locate(wanted, seen) ?: return ActionResult.ScreenChanged

        when (val verdict = policy.evaluate(action, target, capture.snapshot)) {
            is Verdict.Block -> return ActionResult.Blocked(verdict.reason)
            Verdict.Allow -> Unit
            is Verdict.Confirm -> {
                val shown = capture.snapshot
                val request = ConfirmationRequest(
                    level = verdict.level,
                    appLabel = shown.appLabel,
                    target = target.label,
                    pressesEnter = action is AgentAction.PressEnter,
                    draft = shown.nodes.filter { it.role == Role.INPUT }
                        .joinToString("\n") { it.value }.trim(),
                    heading = shown.nodes.firstOrNull { it.role == Role.TEXT }?.label.orEmpty(),
                )
                if (!ConfirmationGate.request(service, request)) return ActionResult.Declined
                // Check again: the screen may have changed while the user was deciding.
                var attempts = 0
                do {
                    delay(SETTLE_MS)
                    reading = read(service, policy)
                    val fresh = (reading as? Reading.Ok)?.capture
                    if (fresh != null) capture = fresh
                } while (++attempts < 4 && fresh?.snapshot?.packageName != shown.packageName)
                if (reading !is Reading.Ok || isLocked() ||
                    capture.snapshot.contextSignature() != shown.contextSignature()
                ) {
                    return ActionResult.ScreenChanged
                }
                target = capture.snapshot.locate(target, shown) ?: return ActionResult.ScreenChanged
                val again = policy.evaluate(action, target, capture.snapshot)
                if (again is Verdict.Block) return ActionResult.Blocked(again.reason)
            }
        }
        val handle = capture.handles[target.id] ?: return ActionResult.ScreenChanged
        return outcome(executor.onNode(action, handle))
    }

    private fun read(service: AccessibilityService, policy: SafetyPolicy): Reading {
        if (isLocked()) return Reading.No(Observation.Blocked(BlockReason.DEVICE_LOCKED))
        val root = service.rootInActiveWindow ?: return Reading.No(Observation.Unavailable)
        val packageName = root.packageName?.toString() ?: return Reading.No(Observation.Unavailable)
        val label = catalog.labelOf(packageName)
        // Decided before traversal, so a blocked app's content is never read at all.
        policy.appBlock(packageName, label)?.let { return Reading.No(Observation.Blocked(it)) }
        return Reading.Ok(ScreenReader.read(root, packageName, label))
    }

    private suspend fun policy() = SafetyPolicy(context.packageName, userBlocked())

    private fun isLocked(): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false

    private fun outcome(success: Boolean) = if (success) ActionResult.Done else ActionResult.Failed

    private fun Observation.asResult(): ActionResult = when (this) {
        is Observation.Blocked -> ActionResult.Blocked(reason)
        Observation.ServiceOff -> ActionResult.ServiceOff
        else -> ActionResult.Failed
    }

    private companion object {
        const val SETTLE_MS = 600L
    }
}
