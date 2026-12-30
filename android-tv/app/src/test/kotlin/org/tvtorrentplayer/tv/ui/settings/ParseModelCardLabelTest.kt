package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class ParseModelCardLabelTest {

    @Test
    fun blankDetailStaysTheTitle() {
        assertEquals("Model", ParseModelCardLabel.line("Model", ""))
    }

    @Test
    fun whitespaceDetailStaysTheTitle() {
        assertEquals("Model", ParseModelCardLabel.line("Model", "   "))
    }

    @Test
    fun automaticParserReadsModelDotAutomaticParser() {
        assertEquals(
            "Model · Automatic parser",
            ParseModelCardLabel.line("Model", "Automatic parser"),
        )
    }
}
