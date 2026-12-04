package com.voicecommand.app.core

/** Languages the assistant listens and replies in. */
enum class AppLanguage(val tag: String, val displayName: String) {
    ENGLISH("en-US", "English"),
    RUSSIAN("ru-RU", "Русский"),
    ARABIC("ar-SA", "العربية");

    companion object {
        /** Matches on the primary subtag, so "ar-EG" still resolves to Arabic. */
        fun fromTag(tag: String?): AppLanguage? {
            val primary = tag?.substringBefore('-')?.lowercase() ?: return null
            return entries.firstOrNull { it.tag.substringBefore('-') == primary }
        }
    }
}

enum class LlmProvider(val displayName: String) {
    GEMINI("Gemini"),
    GROQ("Groq"),
}

object AppConfig {
    /** Free-tier default; overridable in settings so a model retirement never needs a rebuild. */
    const val DEFAULT_GEMINI_MODEL = "gemini-3.8-flash"
    const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/"
    const val DEFAULT_GROQ_MODEL = "openai/gpt-oss-120b"
    const val GROQ_BASE_URL = "https://api.groq.com/openai/v1/"

    const val DEFAULT_WAKE_PHRASE_EN = "hey nova"
    const val DEFAULT_WAKE_PHRASE_RU = "привет нова"
}
