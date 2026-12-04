package com.voicecommand.app.voice

/** Pure text rules for the wake phrase, kept free of Android types so they are unit-testable. */
object WakePhrase {

    private val whitespace = Regex("\\s+")

    fun normalize(text: String): List<String> =
        text.lowercase()
            .replace('ё', 'е')
            .split(whitespace)
            .filter { it.isNotEmpty() && it != UNKNOWN }

    /** True when every word of [phrase] appears in order, side by side, as whole words. */
    fun matches(heard: String, phrase: String): Boolean {
        val wanted = normalize(phrase)
        if (wanted.isEmpty()) return false
        return normalize(heard).windowed(wanted.size).any { it == wanted }
    }

    /** Vosk grammar: only the phrase, with everything else collapsed into the unknown token. */
    fun grammar(phrase: String): String {
        val clean = phrase.lowercase().trim().replace("\\", "").replace("\"", "")
        return "[\"$clean\", \"$UNKNOWN\"]"
    }

    private const val UNKNOWN = "[unk]"
}
