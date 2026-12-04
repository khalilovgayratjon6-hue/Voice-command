package com.voicecommand.app.agent

/** Everything the agent is able to do. Anything not listed here cannot happen. */
sealed interface AgentAction {
    sealed interface OnNode : AgentAction {
        val nodeId: Int
    }

    data class Tap(override val nodeId: Int) : OnNode
    data class LongPress(override val nodeId: Int) : OnNode
    data class TypeText(override val nodeId: Int, val text: String) : OnNode
    data class PressEnter(override val nodeId: Int) : OnNode
    data class Scroll(val down: Boolean) : AgentAction
    data class OpenApp(val packageName: String, val label: String) : AgentAction
    data object Back : AgentAction
    data object Home : AgentAction
    data object Notifications : AgentAction
}

enum class BlockReason {
    SENSITIVE_APP,
    OWN_APP,
    SYSTEM_GUARD,
    PASSWORD_FIELD,
    PAYMENT_FORM,
    CRITICAL_SETTING,
    DEVICE_LOCKED,
}

sealed interface ActionResult {
    data object Done : ActionResult
    data class Blocked(val reason: BlockReason) : ActionResult
    data object Declined : ActionResult
    data object ScreenChanged : ActionResult
    data object Failed : ActionResult
    data object ServiceOff : ActionResult
}

sealed interface Observation {
    data class Screen(val snapshot: ScreenSnapshot) : Observation
    data class Blocked(val reason: BlockReason) : Observation
    data object ServiceOff : Observation
    data object Unavailable : Observation
}

/** The screen as seen by command handlers; implemented by ScreenAgent, faked in tests. */
interface ScreenPort {
    suspend fun observe(): Observation

    /** Node ids in [action] refer to the most recent [observe]. */
    suspend fun perform(action: AgentAction): ActionResult
}
