package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class MaxSizeLabelTest {

    @Test
    fun zeroGbReturnsUnlimited() {
        assertEquals("No limit", MaxSizeLabel.line(0, "Up to 0 GB", "No limit"))
    }

    @Test
    fun negativeGbReturnsUnlimited() {
        assertEquals("No limit", MaxSizeLabel.line(-3, "Up to -3 GB", "No limit"))
    }

    @Test
    fun blankUpToReturnsUnlimited() {
        assertEquals("No limit", MaxSizeLabel.line(8, "", "No limit"))
        assertEquals("No limit", MaxSizeLabel.line(8, "   ", "No limit"))
    }

    @Test
    fun eightGbKeepsTheUpToString() {
        assertEquals("Up to 8 GB", MaxSizeLabel.line(8, "Up to 8 GB", "No limit"))
    }
}
