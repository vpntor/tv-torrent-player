package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchRecentQueryTest {

    @Test
    fun blankQueryLeavesTheHeading() {
        assertEquals("Recent · 2", SearchRecentQuery.line("Recent · 2", ""))
    }

    @Test
    fun whitespaceQueryLeavesTheHeading() {
        assertEquals("Recent · 2", SearchRecentQuery.line("Recent · 2", "   "))
    }

    @Test
    fun firstQueryIsAppended() {
        assertEquals(
            "Recent · 2 · матрица",
            SearchRecentQuery.line("Recent · 2", "матрица"),
        )
    }
}
