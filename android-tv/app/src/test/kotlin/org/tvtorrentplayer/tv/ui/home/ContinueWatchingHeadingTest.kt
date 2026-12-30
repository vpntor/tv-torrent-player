package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class ContinueWatchingHeadingTest {

    @Test
    fun zeroCountLeavesTheTitle() {
        assertEquals("Continue watching", ContinueWatchingHeading.line("Continue watching", 0))
    }

    @Test
    fun positiveCountAppendsTheNumber() {
        assertEquals("Continue watching · 6", ContinueWatchingHeading.line("Continue watching", 6))
    }

    @Test
    fun negativeCountLeavesTheTitle() {
        assertEquals("Continue watching", ContinueWatchingHeading.line("Continue watching", -1))
    }
}
