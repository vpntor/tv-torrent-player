package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class PopularEighthTitleTest {

    private val heading = "Popular · 29 · 17 · Зверь · Точка кипения · Одиссея · Тайна за углом · Руки Вверх! 2 · Тяжёлый люкс · Всё ещё женщина"

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", PopularEighthTitle.line("", "Возвращенец"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(heading, PopularEighthTitle.line(heading, ""))
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(heading, PopularEighthTitle.line(heading, "   "))
    }

    @Test
    fun eighthFilmIsAppended() {
        assertEquals(
            "Popular · 29 · 17 · Зверь · Точка кипения · Одиссея · Тайна за углом · Руки Вверх! 2 · Тяжёлый люкс · Всё ещё женщина · Возвращенец",
            PopularEighthTitle.line(heading, "Возвращенец"),
        )
    }
}
