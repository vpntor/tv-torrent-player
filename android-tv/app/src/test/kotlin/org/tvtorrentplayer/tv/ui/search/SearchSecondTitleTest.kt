package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchSecondTitleTest {

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", SearchSecondTitle.line("", "Матрица: Перезагрузка"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(
            "Results · матрица · 9 · Матрица",
            SearchSecondTitle.line("Results · матрица · 9 · Матрица", ""),
        )
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(
            "Results · матрица · 9 · Матрица",
            SearchSecondTitle.line("Results · матрица · 9 · Матрица", "   "),
        )
    }

    @Test
    fun secondTitleIsAppended() {
        assertEquals(
            "Results · матрица · 9 · Матрица · Матрица: Перезагрузка",
            SearchSecondTitle.line("Results · матрица · 9 · Матрица", "Матрица: Перезагрузка"),
        )
    }
}
