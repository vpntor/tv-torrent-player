package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchSeventhTitleTest {

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", SearchSeventhTitle.line("", "Матрица времени"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(
            "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение · Аниматрица · Матрица Онлайн",
            SearchSeventhTitle.line(
                "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение · Аниматрица · Матрица Онлайн",
                "",
            ),
        )
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(
            "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение · Аниматрица · Матрица Онлайн",
            SearchSeventhTitle.line(
                "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение · Аниматрица · Матрица Онлайн",
                "   ",
            ),
        )
    }

    @Test
    fun seventhTitleIsAppended() {
        assertEquals(
            "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение · Аниматрица · Матрица Онлайн · Матрица времени",
            SearchSeventhTitle.line(
                "Results · матрица · 9 · Матрица · Матрица: Перезагрузка · Матрица: Революция · Матрица: Воскрешение · Аниматрица · Матрица Онлайн",
                "Матрица времени",
            ),
        )
    }
}
