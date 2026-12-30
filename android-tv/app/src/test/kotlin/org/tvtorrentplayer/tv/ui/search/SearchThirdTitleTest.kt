package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchThirdTitleTest {

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", SearchThirdTitle.line("", "Матрица: Революция"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(
            "Results · матрица · 9 · Матрица · Матрица: Перезагрузка",
            SearchThirdTitle.line("Results · матрица · 9 · Матрица · Матрица: Перезагрузка", ""),
        )
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(
            "Results · матрица · 9 · Матрица · Матрица: Перезагрузка",
            SearchThirdTitle.line("Results · матрица · 9 · Матрица · Матрица: Перезагрузка", "   "),
        )
    }

    @Test
    fun thirdTitleIsAppended() {
        assertEquals(
            "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция",
            SearchThirdTitle.line(
                "Results · матрица · 9 · Матрица · Матрица: Перезагрузка",
                "Матрица: Революция",
            ),
        )
    }
}
