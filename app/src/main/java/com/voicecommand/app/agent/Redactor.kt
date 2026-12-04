package com.voicecommand.app.agent

/** Masks card numbers and one-time codes before screen text is stored, spoken or sent anywhere. */
object Redactor {

    private const val HIDDEN = "[hidden]"
    private val longNumber = Regex("(?:\\p{Nd}[ \\u00A0-]?){12,22}\\p{Nd}")
    private val shortCode = Regex("(?<!\\p{Nd})\\p{Nd}(?:[ -]?\\p{Nd}){3,7}(?!\\p{Nd})")
    private val codeHints =
        listOf("code", "otp", "pin", "password", "cvv", "cvc", "код", "пароль", "kod", "رمز", "كلمه المرور")

    fun mentionsCode(text: String): Boolean {
        val words = TextNorm.words(text)
        val phrase = words.joinToString(" ")
        return codeHints.any { hint ->
            if (' ' in hint) phrase.contains(hint) else words.any { it == hint || it.endsWith(hint) }
        }
    }

    /** [sensitiveContext] is set when a nearby element on the same screen mentions a code. */
    fun redact(text: String, sensitiveContext: Boolean = false): String {
        val masked = longNumber.replace(text, HIDDEN)
        return if (sensitiveContext || mentionsCode(masked)) shortCode.replace(masked, HIDDEN) else masked
    }
}
