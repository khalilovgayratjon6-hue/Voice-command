package com.voicecommand.app.voice

import com.voicecommand.app.core.AppLanguage

/** [ok] is false when the command was not carried out, which stops a routine. */
data class CommandReply(val text: String, val language: AppLanguage, val ok: Boolean = true)

/** The seam between hearing and acting. */
fun interface CommandHandler {
    suspend fun handle(command: String, language: AppLanguage): CommandReply
}
