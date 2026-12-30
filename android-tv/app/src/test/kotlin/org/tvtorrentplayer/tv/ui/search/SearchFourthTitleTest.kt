package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchFourthTitleTest {

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", SearchFourthTitle.line("", "Матрица: Воскрешение"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(
            "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция",
            SearchFourthTitle.line(
                "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция",
                "",
            ),
        )
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(
            "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция",
            SearchFourthTitle.line(
                "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция",
                "   ",
            ),
        )
    }

    @Test
    fun fourthTitleIsAppended() {
        assertEquals(
            "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение",
            SearchFourthTitle.line(
                "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция",
                "Матрица: Воскрешение",
            ),
        )
    }
}
