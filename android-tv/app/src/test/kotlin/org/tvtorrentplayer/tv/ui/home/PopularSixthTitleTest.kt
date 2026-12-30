package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class PopularSixthTitleTest {

    private val heading = "Popular · 29 · 17 · Зверь · Точка кипения · Одиссея · Тайна за углом · Руки Вверх! 2"

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", PopularSixthTitle.line("", "Тяжёлый люкс"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(heading, PopularSixthTitle.line(heading, ""))
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(heading, PopularSixthTitle.line(heading, "   "))
    }

    @Test
    fun sixthFilmIsAppended() {
        assertEquals(
            "Popular · 29 · 17 · Зверь · Точка кипения · Одиссея · Тайна за углом · Руки Вверх! 2 · Тяжёлый люкс",
            PopularSixthTitle.line(heading, "Тяжёлый люкс"),
        )
    }
}
