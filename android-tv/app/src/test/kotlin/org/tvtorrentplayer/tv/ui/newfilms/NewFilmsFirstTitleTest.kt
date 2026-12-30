package org.tvtorrentplayer.tv.ui.newfilms

import org.junit.Assert.assertEquals
import org.junit.Test

class NewFilmsFirstTitleTest {

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals("Films 2026 · 40", NewFilmsFirstTitle.line("Films 2026 · 40", ""))
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals("Films 2026 · 40", NewFilmsFirstTitle.line("Films 2026 · 40", "   "))
    }

    @Test
    fun firstTitleIsAppended() {
        assertEquals(
            "Films 2026 · 40 · Одиссея (2026)",
            NewFilmsFirstTitle.line("Films 2026 · 40", "Одиссея (2026)"),
        )
    }
}
