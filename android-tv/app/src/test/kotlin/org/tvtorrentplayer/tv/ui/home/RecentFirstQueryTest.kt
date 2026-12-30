package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentFirstQueryTest {

    @Test
    fun blankQueryLeavesTheHeading() {
        assertEquals("Recent searches · 2", RecentFirstQuery.line("Recent searches · 2", ""))
    }

    @Test
    fun whitespaceQueryLeavesTheHeading() {
        assertEquals("Recent searches · 2", RecentFirstQuery.line("Recent searches · 2", "   "))
    }

    @Test
    fun firstQueryIsAppended() {
        assertEquals(
            "Recent searches · 2 · матрица",
            RecentFirstQuery.line("Recent searches · 2", "матрица"),
        )
    }
}
