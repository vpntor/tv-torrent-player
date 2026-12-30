package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchFifthTitleTest {

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", SearchFifthTitle.line("", "Аниматрица"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(
            "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение",
            SearchFifthTitle.line(
                "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение",
                "",
            ),
        )
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(
            "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение",
            SearchFifthTitle.line(
                "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение",
                "   ",
            ),
        )
    }

    @Test
    fun fifthTitleIsAppended() {
        assertEquals(
            "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение · Аниматрица",
            SearchFifthTitle.line(
                "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение",
                "Аниматрица",
            ),
        )
    }
}
