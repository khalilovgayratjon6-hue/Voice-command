package com.voicecommand.app.agent

/** Shared text folding for English, Russian and Arabic matching. */
object TextNorm {

    private val camel = Regex("(?<=\\p{Ll})(?=\\p{Lu})")
    private val separators = Regex("[^\\p{L}\\p{N}]+")
    private val marks = Regex("[\\p{Mn}\\p{Cf}ـ]")

    fun fold(text: String): String =
        java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKC)
            .lowercase()
            .replace('ё', 'е')
            .replace(Regex("[أإآ]"), "ا")
            .replace(marks, "")
            .replace('ة', 'ه')
            .replace('ى', 'ي')

    /** Words of a label or view id; "btn_sendMessage" becomes btn, send, message. */
    fun words(text: String): List<String> =
        fold(text.replace(camel, " ")).split(separators).filter { it.isNotEmpty() }

    fun phrase(text: String): String = words(text).joinToString(" ")
}
