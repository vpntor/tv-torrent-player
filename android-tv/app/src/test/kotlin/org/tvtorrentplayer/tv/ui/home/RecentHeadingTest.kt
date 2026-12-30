package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentHeadingTest {

    @Test
    fun zeroCountLeavesTheTitle() {
        assertEquals("Recent searches", RecentHeading.line("Recent searches", 0))
    }

    @Test
    fun positiveCountAppendsTheNumber() {
        assertEquals("Recent searches · 2", RecentHeading.line("Recent searches", 2))
    }

    @Test
    fun negativeCountLeavesTheTitle() {
        assertEquals("Recent searches", RecentHeading.line("Recent searches", -1))
    }
}
