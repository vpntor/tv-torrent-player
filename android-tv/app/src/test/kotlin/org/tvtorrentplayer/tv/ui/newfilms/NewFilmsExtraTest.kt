package org.tvtorrentplayer.tv.ui.newfilms

import org.junit.Assert.assertEquals
import org.junit.Test

class NewFilmsExtraTest {

    @Test
    fun zeroHiddenLeavesTheTitle() {
        assertEquals("Films 2026 · 40", NewFilmsExtra.line("Films 2026 · 40", 0))
    }

    @Test
    fun negativeHiddenLeavesTheTitle() {
        assertEquals("Films 2026 · 40", NewFilmsExtra.line("Films 2026 · 40", -1))
    }

    @Test
    fun positiveHiddenAppendsTheNumber() {
        assertEquals("Films 2026 · 40 · 3", NewFilmsExtra.line("Films 2026 · 40", 3))
    }
}
