package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class UiLanguageHeadingTest {

    @Test
    fun blankLabelStaysTheTitle() {
        assertEquals("Language", UiLanguageHeading.line("Language", ""))
        assertEquals("Language", UiLanguageHeading.line("Language", "   "))
    }

    @Test
    fun englishAppendsTheLabel() {
        assertEquals("Language · English", UiLanguageHeading.line("Language", "English"))
    }
}
