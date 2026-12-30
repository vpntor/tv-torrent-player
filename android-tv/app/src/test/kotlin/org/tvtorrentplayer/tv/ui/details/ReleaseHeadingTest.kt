package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseHeadingTest {

    @Test
    fun zeroCountLeavesTheTitle() {
        assertEquals("Releases", ReleaseHeading.line("Releases", 0))
    }

    @Test
    fun negativeCountLeavesTheTitle() {
        assertEquals("Releases", ReleaseHeading.line("Releases", -1))
    }

    @Test
    fun positiveCountAppendsTheNumber() {
        assertEquals("Releases · 10", ReleaseHeading.line("Releases", 10))
    }
}
