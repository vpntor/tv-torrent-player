package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class MinSeedersLabelTest {

    @Test
    fun negativeCountReturnsEmpty() {
        assertEquals("", MinSeedersLabel.line(-1, "50 seeders"))
    }

    @Test
    fun blankFormattedReturnsTheCount() {
        assertEquals("50", MinSeedersLabel.line(50, ""))
        assertEquals("12", MinSeedersLabel.line(12, "   "))
    }

    @Test
    fun formattedValueIsKept() {
        assertEquals("50 seeders", MinSeedersLabel.line(50, "50 seeders"))
    }
}
