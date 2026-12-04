package com.voicecommand.app.llm

import com.voicecommand.app.agent.AppFinder
import com.voicecommand.app.agent.Observation
import com.voicecommand.app.agent.OfflineCommandParser
import com.voicecommand.app.agent.Replies
import com.voicecommand.app.agent.ScreenCommand
import com.voicecommand.app.agent.ScreenCommandHandler
import com.voicecommand.app.agent.ScreenPort
import com.voicecommand.app.agent.TextNorm
import com.voicecommand.app.core.AppConfig
import com.voicecommand.app.core.AppLanguage
import com.voicecommand.app.core.LlmProvider
import com.voicecommand.app.core.VoiceSettings
import com.voicecommand.app.voice.CommandHandler
import com.voicecommand.app.voice.CommandReply
import kotlinx.coroutines.withTimeoutOrNull

/** Hybrid routing: simple commands stay on the phone; the rest goes to the chosen model. */
class BrainCommandHandler(
    private val offline: ScreenCommandHandler,
    private val screen: ScreenPort,
    private val apps: AppFinder,
    private val http: HttpPost,
    private val settings: suspend () -> VoiceSettings,
    private val apiKey: suspend (LlmProvider) -> String?,
    private val online: () -> Boolean,
) : CommandHandler {

    override suspend fun handle(command: String, language: AppLanguage): CommandReply {
        val current = settings()
        val parsed = OfflineCommandParser.parse(command)
        if (!current.cloudEnabled || !online()) {
            if (parsed != null) return offline.run(parsed, language)
            val why = if (current.cloudEnabled) Replies.needNetwork(language) else Replies.unknown(language)
            return CommandReply(why, language, ok = false)
        }
        if (parsed != null && isSimple(parsed)) return offline.run(parsed, language)
        val key = apiKey(current.provider)
            ?: return parsed?.let { offline.run(it, language) }
                ?: CommandReply(Replies.needKey(language), language, ok = false)
        return think(command, language, current, key)
    }

    private suspend fun isSimple(command: ScreenCommand): Boolean = when (command) {
        ScreenCommand.ReadScreen, ScreenCommand.Back, ScreenCommand.Home,
        ScreenCommand.Notifications, is ScreenCommand.Scroll -> true
        is ScreenCommand.Open -> apps.find(command.app) != null
        is ScreenCommand.Tap -> TextNorm.words(command.target).size <= 3 &&
            (screen.observe() as? Observation.Screen)?.snapshot?.findByName(command.target) != null
        is ScreenCommand.Type -> false
    }

    private suspend fun think(
        command: String,
        language: AppLanguage,
        current: VoiceSettings,
        key: String,
    ): CommandReply {
        fun failure(text: String) = CommandReply(text, language, ok = false)
        val system = Tools.systemPrompt(language)
        val chat: LlmChat
        val screenLimit: Int
        when (current.provider) {
            LlmProvider.GEMINI -> {
                chat = GeminiChat(http, AppConfig.GEMINI_BASE_URL, key, current.geminiModel, system, Tools.all)
                screenLimit = 12_000
            }
            LlmProvider.GROQ -> {
                // Groq's free tier allows few tokens per minute, so screens are sent shorter.
                chat = GroqChat(http, AppConfig.GROQ_BASE_URL, key, current.groqModel, system, Tools.all)
                screenLimit = 4_000
            }
        }
        return try {
            val outcome = withTimeoutOrNull(TASK_TIMEOUT_MS) {
                TaskRunner(screen, apps, screenLimit).run(command, chat)
            }
            when (outcome) {
                null, TaskOutcome.GaveUp -> failure(Replies.gaveUp(language))
                is TaskOutcome.Answer -> CommandReply(outcome.text, language)
                is TaskOutcome.Refused -> failure(Replies.result(outcome.result, language))
            }
        } catch (e: LlmException) {
            failure(Replies.model(e.error, language))
        }
    }

    private companion object {
        const val TASK_TIMEOUT_MS = 180_000L
    }
}
