package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class PopularSeriesTest {

    @Test
    fun zeroCountLeavesTheHeading() {
        assertEquals("Popular · 18", PopularSeries.line("Popular · 18", 0))
    }

    @Test
    fun negativeCountLeavesTheHeading() {
        assertEquals("Popular · 18", PopularSeries.line("Popular · 18", -1))
    }

    @Test
    fun positiveCountAppendsTheNumber() {
        assertEquals("Popular · 18 · 4", PopularSeries.line("Popular · 18", 4))
    }
}
