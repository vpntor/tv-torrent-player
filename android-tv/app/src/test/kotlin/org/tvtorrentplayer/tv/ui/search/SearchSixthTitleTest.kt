package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchSixthTitleTest {

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", SearchSixthTitle.line("", "Матрица Онлайн"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(
            "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение · Аниматрица",
            SearchSixthTitle.line(
                "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение · Аниматрица",
                "",
            ),
        )
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(
            "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение · Аниматрица",
            SearchSixthTitle.line(
                "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение · Аниматрица",
                "   ",
            ),
        )
    }

    @Test
    fun sixthTitleIsAppended() {
        assertEquals(
            "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение · Аниматрица · Матрица Онлайн",
            SearchSixthTitle.line(
                "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение · Аниматрица",
                "Матрица Онлайн",
            ),
        )
    }
}
