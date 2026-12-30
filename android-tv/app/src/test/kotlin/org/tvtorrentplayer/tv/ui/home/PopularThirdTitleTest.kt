package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class PopularThirdTitleTest {

    private val heading = "Popular · 29 · 17 · Зверь · Точка кипения"

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", PopularThirdTitle.line("", "Одиссея"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(heading, PopularThirdTitle.line(heading, ""))
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(heading, PopularThirdTitle.line(heading, "   "))
    }

    @Test
    fun thirdFilmIsAppended() {
        assertEquals(
            "Popular · 29 · 17 · Зверь · Точка кипения · Одиссея",
            PopularThirdTitle.line(heading, "Одиссея"),
        )
    }
}
