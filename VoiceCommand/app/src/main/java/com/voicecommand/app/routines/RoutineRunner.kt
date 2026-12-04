package com.voicecommand.app.routines

import com.voicecommand.app.agent.ActionResult
import com.voicecommand.app.agent.AgentAction
import com.voicecommand.app.agent.AppFinder
import com.voicecommand.app.agent.BlockReason
import com.voicecommand.app.agent.Observation
import com.voicecommand.app.agent.Replies
import com.voicecommand.app.agent.Role
import com.voicecommand.app.agent.ScreenPort
import com.voicecommand.app.core.AppLanguage
import com.voicecommand.app.voice.CommandHandler
import com.voicecommand.app.voice.CommandReply
import kotlinx.coroutines.delay

enum class SmsResult { SENT, DECLINED, NO_PERMISSION, LOCKED, SERVICE_OFF, FAILED }

/** Phone features a routine needs besides the screen. */
interface RoutineDevice {
    fun serviceReady(): Boolean
    fun isLocked(): Boolean
    suspend fun openLink(uri: String): ActionResult
    fun wifiOn(): Boolean
    fun openWifiPanel(): Boolean

    /** Must obtain the user's on-screen approval before sending. */
    suspend fun sendSms(number: String, text: String): SmsResult
}

/** Runs steps in order and stops at the first one that fails, is blocked or is refused. */
class RoutineRunner(
    private val device: RoutineDevice,
    private val screen: ScreenPort,
    private val apps: AppFinder,
    private val commands: CommandHandler,
    private val pause: suspend (Long) -> Unit = { delay(it) },
) {

    suspend fun run(routine: Routine, language: AppLanguage): CommandReply {
        val steps = when (val parsed = RoutineScript.parse(routine.script)) {
            is Parsed.Ok -> parsed.steps
            is Parsed.Error -> return CommandReply(Replies.routineBroken(language, routine.name), language, ok = false)
        }
        val spoken = mutableListOf<String>()
        steps.forEachIndexed { index, step ->
            val problem = execute(step, language, spoken)
            if (problem != null) {
                val text = (spoken + Replies.routineStopped(language, index + 1, problem)).joinToString(". ")
                return CommandReply(text, language, ok = false)
            }
        }
        return CommandReply((spoken + Replies.routineDone(language, routine.name)).joinToString(". "), language)
    }

    /** Returns null on success, otherwise the reason in the user's language. */
    private suspend fun execute(step: Step, l: AppLanguage, spoken: MutableList<String>): String? {
        if (step is Step.Say) {
            spoken += step.text
            return null
        }
        if (step is Step.Wait) {
            pause(step.seconds * 1_000L)
            return null
        }
        if (device.isLocked()) return Replies.blocked(l, BlockReason.DEVICE_LOCKED)
        if (step is Step.Do) {
            val reply = commands.handle(step.command, l)
            if (!reply.ok) return reply.text
            if (reply.text != Replies.done(l)) spoken += reply.text.trimEnd('.')
            return null
        }
        if (!device.serviceReady()) return Replies.serviceOff(l)
        return when (step) {
            is Step.Open -> {
                val app = apps.find(step.app) ?: return Replies.notFound(l, step.app)
                launched(screen.perform(AgentAction.OpenApp(app.packageName, app.label)), l)
            }
            is Step.Link -> launched(device.openLink(step.uri), l)
            is Step.Wifi -> wifi(step.on, l)
            is Step.Sms -> when (device.sendSms(step.number, step.text)) {
                SmsResult.SENT -> null
                SmsResult.DECLINED -> Replies.declined(l)
                SmsResult.NO_PERMISSION -> Replies.smsPermission(l)
                SmsResult.LOCKED -> Replies.blocked(l, BlockReason.DEVICE_LOCKED)
                SmsResult.SERVICE_OFF -> Replies.serviceOff(l)
                SmsResult.FAILED -> Replies.smsFailed(l)
            }
            is Step.Say, is Step.Wait, is Step.Do -> null
        }
    }

    private suspend fun launched(result: ActionResult, l: AppLanguage): String? {
        if (result != ActionResult.Done) return Replies.result(result, l)
        pause(APP_LOAD_MS)
        return null
    }

    /** Android does not let apps switch Wi-Fi, so the system panel is opened and its switch used. */
    private suspend fun wifi(on: Boolean, l: AppLanguage): String? {
        if (device.wifiOn() == on) return null
        if (!device.openWifiPanel()) return Replies.failed(l)
        pause(APP_LOAD_MS)
        val toggle = (screen.observe() as? Observation.Screen)?.snapshot?.nodes?.firstOrNull { node ->
            val label = node.label.lowercase().replace("-", "")
            node.role == Role.TOGGLE && node.checked == !on && "wifi" in label
        }
        if (toggle != null) {
            val result = screen.perform(AgentAction.Tap(toggle.id))
            if (result == ActionResult.Declined || result is ActionResult.Blocked) {
                return Replies.result(result, l)
            }
        }
        // If the switch was not recognised, the user has this long to flip it by hand.
        repeat(WIFI_POLLS) {
            if (device.wifiOn() == on) {
                pause(POLL_MS)
                screen.perform(AgentAction.Back)
                return null
            }
            pause(POLL_MS)
        }
        return Replies.wifiUnchanged(l)
    }

    private companion object {
        const val APP_LOAD_MS = 1_500L
        const val POLL_MS = 500L
        const val WIFI_POLLS = 30
    }
}

/** User routines take priority; everything else goes to [next]. Routine steps never start routines. */
class RoutineCommandHandler(
    private val routines: suspend () -> List<Routine>,
    private val runner: RoutineRunner,
    private val next: CommandHandler,
) : CommandHandler {
    override suspend fun handle(command: String, language: AppLanguage): CommandReply {
        val routine = RoutineMatcher.find(command, routines())
        return if (routine != null) runner.run(routine, language) else next.handle(command, language)
    }
}
