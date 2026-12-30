package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchFirstTitleTest {

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", SearchFirstTitle.line("", "Матрица"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(
            "Results · матрица · 9",
            SearchFirstTitle.line("Results · матрица · 9", ""),
        )
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(
            "Results · матрица · 9",
            SearchFirstTitle.line("Results · матрица · 9", "   "),
        )
    }

    @Test
    fun firstTitleIsAppended() {
        assertEquals(
            "Results · матрица · 9 · Матрица",
            SearchFirstTitle.line("Results · матрица · 9", "Матрица"),
        )
    }
}
