package org.tvtorrentplayer.tv.ui.newfilms

import org.junit.Assert.assertEquals
import org.junit.Test

class NewFilmsHeadingTest {

    @Test
    fun zeroCountLeavesTheTitle() {
        assertEquals("Films 2026", NewFilmsHeading.line("Films 2026", 0))
    }

    @Test
    fun positiveCountAppendsTheNumber() {
        assertEquals("Films 2026 · 18", NewFilmsHeading.line("Films 2026", 18))
    }

    @Test
    fun negativeCountLeavesTheTitle() {
        assertEquals("Films 2026", NewFilmsHeading.line("Films 2026", -1))
    }
}
