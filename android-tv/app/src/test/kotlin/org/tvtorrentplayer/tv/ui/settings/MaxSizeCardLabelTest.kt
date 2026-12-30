package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class MaxSizeCardLabelTest {

    @Test
    fun blankDetailStaysTheTitle() {
        assertEquals("Maximum size", MaxSizeCardLabel.line("Maximum size", ""))
    }

    @Test
    fun whitespaceDetailStaysTheTitle() {
        assertEquals("Maximum size", MaxSizeCardLabel.line("Maximum size", "   "))
    }

    @Test
    fun eightGbReadsMaximumSizeDotUpTo() {
        assertEquals(
            "Maximum size · Up to 8 GB",
            MaxSizeCardLabel.line("Maximum size", "Up to 8 GB"),
        )
    }
}
