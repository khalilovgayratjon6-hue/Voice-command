package com.voicecommand.app.voice

import com.voicecommand.app.core.AppLanguage

/** Chooses the reply language from the dominant script of a transcript. */
object LanguageDetector {

    fun detect(text: String, fallback: AppLanguage): AppLanguage {
        val counts = mutableMapOf<AppLanguage, Int>()
        for (char in text) {
            if (!char.isLetter()) continue
            val language = when (Character.UnicodeScript.of(char.code)) {
                Character.UnicodeScript.LATIN -> AppLanguage.ENGLISH
                Character.UnicodeScript.CYRILLIC -> AppLanguage.RUSSIAN
                Character.UnicodeScript.ARABIC -> AppLanguage.ARABIC
                else -> continue
            }
            counts[language] = (counts[language] ?: 0) + 1
        }
        val best = counts.values.maxOrNull() ?: return fallback
        // A tie goes to the language the user selected.
        if (counts[fallback] == best) return fallback
        return counts.entries.first { it.value == best }.key
    }
}
