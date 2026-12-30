package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchSecondQueryTest {

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", SearchSecondQuery.line("", "чернобыль"))
    }

    @Test
    fun blankQueryLeavesTheHeading() {
        assertEquals(
            "Recent · 2 · матрица",
            SearchSecondQuery.line("Recent · 2 · матрица", ""),
        )
    }

    @Test
    fun whitespaceQueryLeavesTheHeading() {
        assertEquals(
            "Recent · 2 · матрица",
            SearchSecondQuery.line("Recent · 2 · матрица", "   "),
        )
    }

    @Test
    fun secondQueryIsAppended() {
        assertEquals(
            "Recent · 2 · матрица · чернобыль",
            SearchSecondQuery.line("Recent · 2 · матрица", "чернобыль"),
        )
    }
}
