package com.voicecommand.app.agent

import com.voicecommand.app.core.AppLanguage
import com.voicecommand.app.voice.CommandHandler
import com.voicecommand.app.voice.CommandReply

/** Commands handled entirely on the phone. */
class ScreenCommandHandler(private val agent: ScreenPort, private val catalog: AppFinder) :
    CommandHandler {

    override suspend fun handle(command: String, language: AppLanguage): CommandReply {
        val parsed = OfflineCommandParser.parse(command)
            ?: return failure(Replies.unknown(language), language)
        return run(parsed, language)
    }

    suspend fun run(command: ScreenCommand, l: AppLanguage): CommandReply = when (command) {
        ScreenCommand.Back -> report(agent.perform(AgentAction.Back), l)
        ScreenCommand.Home -> report(agent.perform(AgentAction.Home), l)
        ScreenCommand.Notifications -> report(agent.perform(AgentAction.Notifications), l)
        is ScreenCommand.Scroll -> report(agent.perform(AgentAction.Scroll(command.down)), l)
        is ScreenCommand.Open -> {
            val app = catalog.find(command.app)
            if (app == null) failure(Replies.notFound(l, command.app), l)
            else report(agent.perform(AgentAction.OpenApp(app.packageName, app.label)), l)
        }
        ScreenCommand.ReadScreen -> withScreen(l) {
            CommandReply(it.readableText().ifBlank { Replies.empty(l) }, l)
        }
        is ScreenCommand.Tap -> withScreen(l) { screen ->
            val node = screen.findByName(command.target)
            if (node == null) failure(Replies.notFound(l, command.target), l)
            else report(agent.perform(AgentAction.Tap(node.id)), l)
        }
        is ScreenCommand.Type -> withScreen(l) { screen ->
            val node = screen.inputTarget()
            if (node == null) failure(Replies.noInput(l), l)
            else report(agent.perform(AgentAction.TypeText(node.id, command.text)), l)
        }
    }

    private suspend fun withScreen(
        l: AppLanguage,
        use: suspend (ScreenSnapshot) -> CommandReply,
    ): CommandReply = when (val seen = agent.observe()) {
        is Observation.Screen -> use(seen.snapshot)
        is Observation.Blocked -> failure(Replies.blocked(l, seen.reason), l)
        Observation.ServiceOff -> failure(Replies.serviceOff(l), l)
        Observation.Unavailable -> failure(Replies.failed(l), l)
    }

    private fun report(result: ActionResult, l: AppLanguage) =
        CommandReply(Replies.result(result, l), l, ok = result == ActionResult.Done)

    private fun failure(text: String, l: AppLanguage) = CommandReply(text, l, ok = false)
}
