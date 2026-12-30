package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class PopularFifthTitleTest {

    private val heading = "Popular · 29 · 17 · Зверь · Точка кипения · Одиссея · Тайна за углом"

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", PopularFifthTitle.line("", "Руки Вверх! 2"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(heading, PopularFifthTitle.line(heading, ""))
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(heading, PopularFifthTitle.line(heading, "   "))
    }

    @Test
    fun fifthFilmIsAppended() {
        assertEquals(
            "Popular · 29 · 17 · Зверь · Точка кипения · Одиссея · Тайна за углом · Руки Вверх! 2",
            PopularFifthTitle.line(heading, "Руки Вверх! 2"),
        )
    }
}
