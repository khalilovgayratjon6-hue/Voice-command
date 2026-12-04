package com.voicecommand.app.voice

/** Splits long replies (screen summaries) to fit the text-to-speech input limit. */
object SpeechChunker {

    private val breaks = charArrayOf('.', '!', '?', '؟', '\n')

    fun split(text: String, limit: Int): List<String> {
        require(limit > 0) { "limit must be positive" }
        val chunks = mutableListOf<String>()
        var rest = text.trim()
        while (rest.length > limit) {
            val window = rest.substring(0, limit)
            val sentenceEnd = window.lastIndexOfAny(breaks) + 1
            val cut = when {
                sentenceEnd > 0 -> sentenceEnd
                window.lastIndexOf(' ') > 0 -> window.lastIndexOf(' ')
                else -> limit
            }
            rest.substring(0, cut).trim().let { if (it.isNotEmpty()) chunks.add(it) }
            rest = rest.substring(cut).trim()
        }
        if (rest.isNotEmpty()) chunks.add(rest)
        return chunks
    }
}
