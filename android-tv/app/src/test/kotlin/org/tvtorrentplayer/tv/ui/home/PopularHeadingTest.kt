package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class PopularHeadingTest {

    @Test
    fun zeroCountLeavesTheTitle() {
        assertEquals("Popular", PopularHeading.line("Popular", 0))
    }

    @Test
    fun positiveCountAppendsTheNumber() {
        assertEquals("Popular · 18", PopularHeading.line("Popular", 18))
    }

    @Test
    fun negativeCountLeavesTheTitle() {
        assertEquals("Popular", PopularHeading.line("Popular", -1))
    }
}
