package org.tvtorrentplayer.tv.ui.newfilms

import org.junit.Assert.assertEquals
import org.junit.Test

class NewFilmsSeriesTest {

    @Test
    fun zeroCountLeavesTheTitle() {
        assertEquals("Films 2026 · 39", NewFilmsSeries.line("Films 2026 · 39", 0))
    }

    @Test
    fun negativeCountLeavesTheTitle() {
        assertEquals("Films 2026 · 39", NewFilmsSeries.line("Films 2026 · 39", -1))
    }

    @Test
    fun positiveCountAppendsTheNumber() {
        assertEquals("Films 2026 · 39 · 4", NewFilmsSeries.line("Films 2026 · 39", 4))
    }
}
