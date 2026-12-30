package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentSecondQueryTest {

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", RecentSecondQuery.line("", "чернобыль"))
    }

    @Test
    fun blankQueryLeavesTheHeading() {
        assertEquals(
            "Recent searches · 2 · матрица",
            RecentSecondQuery.line("Recent searches · 2 · матрица", ""),
        )
    }

    @Test
    fun whitespaceQueryLeavesTheHeading() {
        assertEquals(
            "Recent searches · 2 · матрица",
            RecentSecondQuery.line("Recent searches · 2 · матрица", "   "),
        )
    }

    @Test
    fun secondQueryIsAppended() {
        assertEquals(
            "Recent searches · 2 · матрица · чернобыль",
            RecentSecondQuery.line("Recent searches · 2 · матрица", "чернобыль"),
        )
    }
}
