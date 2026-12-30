package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class PopularSeventhTitleTest {

    private val heading = "Popular · 29 · 17 · Зверь · Точка кипения · Одиссея · Тайна за углом · Руки Вверх! 2 · Тяжёлый люкс"

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", PopularSeventhTitle.line("", "Всё ещё женщина"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(heading, PopularSeventhTitle.line(heading, ""))
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(heading, PopularSeventhTitle.line(heading, "   "))
    }

    @Test
    fun seventhFilmIsAppended() {
        assertEquals(
            "Popular · 29 · 17 · Зверь · Точка кипения · Одиссея · Тайна за углом · Руки Вверх! 2 · Тяжёлый люкс · Всё ещё женщина",
            PopularSeventhTitle.line(heading, "Всё ещё женщина"),
        )
    }
}
