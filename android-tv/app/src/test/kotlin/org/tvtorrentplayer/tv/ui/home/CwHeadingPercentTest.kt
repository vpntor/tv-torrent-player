package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class CwHeadingPercentTest {

    private val heading = "Continue watching · 9"

    @Test
    fun blankHeadingIsUnchanged() {
        assertEquals("", CwHeadingPercent.line("", 4))
    }

    @Test
    fun nullPercentLeavesTheHeading() {
        assertEquals(heading, CwHeadingPercent.line(heading, null))
    }

    @Test
    fun percentBelowZeroLeavesTheHeading() {
        assertEquals(heading, CwHeadingPercent.line(heading, -1))
    }

    @Test
    fun percentAboveOneHundredLeavesTheHeading() {
        assertEquals(heading, CwHeadingPercent.line(heading, 101))
    }

    @Test
    fun percentFourAppendsThePercent() {
        assertEquals("Continue watching · 9 · 4%", CwHeadingPercent.line(heading, 4))
    }

    @Test
    fun percentZeroIsKept() {
        assertEquals("$heading · 0%", CwHeadingPercent.line(heading, 0))
    }

    @Test
    fun percentOneHundredIsKept() {
        assertEquals("$heading · 100%", CwHeadingPercent.line(heading, 100))
    }
}
