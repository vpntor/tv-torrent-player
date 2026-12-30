package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioLanguagesCardLabelTest {

    @Test
    fun blankLanguagesStaysTheTitle() {
        assertEquals("Audio languages", AudioLanguagesCardLabel.line("Audio languages", ""))
    }

    @Test
    fun whitespaceLanguagesStaysTheTitle() {
        assertEquals("Audio languages", AudioLanguagesCardLabel.line("Audio languages", "   "))
    }

    @Test
    fun englishReadsAudioLanguagesDotEnglish() {
        assertEquals(
            "Audio languages · English",
            AudioLanguagesCardLabel.line("Audio languages", "English"),
        )
    }
}
