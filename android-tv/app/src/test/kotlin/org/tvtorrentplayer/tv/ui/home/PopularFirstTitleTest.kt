package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class PopularFirstTitleTest {

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals("Popular · 30 · 17", PopularFirstTitle.line("Popular · 30 · 17", ""))
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals("Popular · 30 · 17", PopularFirstTitle.line("Popular · 30 · 17", "   "))
    }

    @Test
    fun firstTitleIsAppended() {
        assertEquals(
            "Popular · 30 · 17 · Зверь (2026)",
            PopularFirstTitle.line("Popular · 30 · 17", "Зверь (2026)"),
        )
    }
}
