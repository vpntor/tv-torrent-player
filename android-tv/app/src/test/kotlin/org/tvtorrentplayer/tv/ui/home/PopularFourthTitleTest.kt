package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class PopularFourthTitleTest {

    private val heading = "Popular · 29 · 17 · Зверь · Точка кипения · Одиссея"

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", PopularFourthTitle.line("", "Тайна за углом"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(heading, PopularFourthTitle.line(heading, ""))
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(heading, PopularFourthTitle.line(heading, "   "))
    }

    @Test
    fun fourthFilmIsAppended() {
        assertEquals(
            "Popular · 29 · 17 · Зверь · Точка кипения · Одиссея · Тайна за углом",
            PopularFourthTitle.line(heading, "Тайна за углом"),
        )
    }
}
