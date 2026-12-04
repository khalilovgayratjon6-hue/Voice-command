package com.voicecommand.app.voice

import com.voicecommand.app.core.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceRulesTest {

    @Test
    fun wakePhraseMatchesWholeAdjacentWords() {
        assertTrue(WakePhrase.matches("hey nova", "hey nova"))
        assertTrue(WakePhrase.matches("[unk] Hey   Nova [unk]", "hey nova"))
        assertTrue(WakePhrase.matches("привет нова", "привет нова"))
        assertFalse(WakePhrase.matches("hey novak", "hey nova"))
        assertFalse(WakePhrase.matches("hey there nova", "hey nova"))
        assertFalse(WakePhrase.matches("nova", "hey nova"))
        assertFalse(WakePhrase.matches("anything", "  "))
    }

    @Test
    fun grammarCannotBeBrokenByQuotes() {
        assertEquals("[\"hey nova\", \"[unk]\"]", WakePhrase.grammar(" Hey \"Nova\\ "))
    }

    @Test
    fun replyLanguageFollowsTheScript() {
        assertEquals(AppLanguage.RUSSIAN, LanguageDetector.detect("открой Telegram пожалуйста", AppLanguage.ENGLISH))
        assertEquals(AppLanguage.ARABIC, LanguageDetector.detect("افتح الإعدادات", AppLanguage.ENGLISH))
        assertEquals(AppLanguage.ENGLISH, LanguageDetector.detect("open settings", AppLanguage.ARABIC))
        assertEquals(AppLanguage.ARABIC, LanguageDetector.detect("123 !", AppLanguage.ARABIC))
        assertEquals(AppLanguage.RUSSIAN, LanguageDetector.detect("ab вг", AppLanguage.RUSSIAN))
    }

    @Test
    fun longRepliesSplitAtSentencesThenSpaces() {
        assertEquals(listOf("One.", "Two three"), SpeechChunker.split("One. Two three", 10))
        assertEquals(listOf("abcd", "efgh", "ij"), SpeechChunker.split("abcdefghij", 4))
        assertEquals(emptyList<String>(), SpeechChunker.split("   ", 5))
        assertTrue(SpeechChunker.split("word ".repeat(500), 100).all { it.length <= 100 })
    }

    @Test
    fun languageTagsMatchOnPrimarySubtag() {
        assertEquals(AppLanguage.ARABIC, AppLanguage.fromTag("ar-EG"))
        assertEquals(null, AppLanguage.fromTag("uz-UZ"))
        assertEquals(null, AppLanguage.fromTag(null))
    }
}
