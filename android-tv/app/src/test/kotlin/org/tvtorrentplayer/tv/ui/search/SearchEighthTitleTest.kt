package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchEighthTitleTest {

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", SearchEighthTitle.line("", "Двойная матрица"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(
            "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение · Аниматрица · Матрица Онлайн · Матрица времени",
            SearchEighthTitle.line(
                "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение · Аниматрица · Матрица Онлайн · Матрица времени",
                "",
            ),
        )
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(
            "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение · Аниматрица · Матрица Онлайн · Матрица времени",
            SearchEighthTitle.line(
                "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение · Аниматрица · Матрица Онлайн · Матрица времени",
                "   ",
            ),
        )
    }

    @Test
    fun eighthTitleIsAppended() {
        assertEquals(
            "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение · Аниматрица · Матрица Онлайн · Матрица времени · Двойная матрица",
            SearchEighthTitle.line(
                "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение · Аниматрица · Матрица Онлайн · Матрица времени",
                "Двойная матрица",
            ),
        )
    }
}
