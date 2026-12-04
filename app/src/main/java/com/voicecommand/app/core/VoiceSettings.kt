package com.voicecommand.app.core

data class VoiceSettings(
    val commandLanguage: AppLanguage = AppLanguage.ENGLISH,
    val wakeLanguage: AppLanguage = AppLanguage.ENGLISH,
    val wakeEnabled: Boolean = true,
    val spokenReplies: Boolean = true,
    /** Extra apps the user never wants touched, on top of the built-in rules. */
    val blockedApps: Set<String> = emptySet(),
    /** Off until the user opts in, because cloud reasoning sends screen text off the phone. */
    val cloudEnabled: Boolean = false,
    val provider: LlmProvider = LlmProvider.GEMINI,
    val geminiModel: String = AppConfig.DEFAULT_GEMINI_MODEL,
    val groqModel: String = AppConfig.DEFAULT_GROQ_MODEL,
    /** Floating status over other apps while listening and acting. */
    val pillEnabled: Boolean = true,
) {
    /** Only the fields that require the listening session to restart. */
    fun listeningSettings(): VoiceSettings =
        VoiceSettings(commandLanguage, wakeLanguage, wakeEnabled, spokenReplies)

    val wakePhrase: String
        get() = if (wakeLanguage == AppLanguage.RUSSIAN) {
            AppConfig.DEFAULT_WAKE_PHRASE_RU
        } else {
            AppConfig.DEFAULT_WAKE_PHRASE_EN
        }
}
