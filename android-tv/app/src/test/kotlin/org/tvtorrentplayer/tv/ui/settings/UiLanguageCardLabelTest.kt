package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class UiLanguageCardLabelTest {

    @Test
    fun blankLanguageStaysTheTitle() {
        assertEquals("Language", UiLanguageCardLabel.line("Language", ""))
    }

    @Test
    fun whitespaceLanguageStaysTheTitle() {
        assertEquals("Language", UiLanguageCardLabel.line("Language", "   "))
    }

    @Test
    fun englishReadsLanguageDotEnglish() {
        assertEquals("Language · English", UiLanguageCardLabel.line("Language", "English"))
    }
}
