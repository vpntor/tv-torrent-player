package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class CwTitlePercentTest {

    private val title = "Собачьи звёзды (2026)"

    @Test
    fun nullPercentLeavesTheTitle() {
        assertEquals(title, CwTitlePercent.line(title, null))
    }

    @Test
    fun percentBelowZeroLeavesTheTitle() {
        assertEquals(title, CwTitlePercent.line(title, -1))
    }

    @Test
    fun percentAboveOneHundredLeavesTheTitle() {
        assertEquals(title, CwTitlePercent.line(title, 101))
    }

    @Test
    fun percentFourAppendsThePercent() {
        assertEquals("Собачьи звёзды (2026) · 4%", CwTitlePercent.line(title, 4))
    }

    @Test
    fun percentZeroIsKept() {
        assertEquals("$title · 0%", CwTitlePercent.line(title, 0))
    }

    @Test
    fun percentOneHundredIsKept() {
        assertEquals("$title · 100%", CwTitlePercent.line(title, 100))
    }
}
