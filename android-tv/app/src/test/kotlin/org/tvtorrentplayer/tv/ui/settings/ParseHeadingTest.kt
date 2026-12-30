package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class ParseHeadingTest {

    @Test
    fun blankDetailStaysTheHeader() {
        assertEquals("Parse model", ParseHeading.line("Parse model", ""))
    }

    @Test
    fun whitespaceDetailStaysTheHeader() {
        assertEquals("Parse model", ParseHeading.line("Parse model", "   "))
    }

    @Test
    fun namedChoiceFollowsTheHeader() {
        assertEquals(
            "Parse model · Automatic parser",
            ParseHeading.line("Parse model", "Automatic parser"),
        )
    }
}
