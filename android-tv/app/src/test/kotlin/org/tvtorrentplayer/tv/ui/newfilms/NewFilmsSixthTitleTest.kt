package org.tvtorrentplayer.tv.ui.newfilms

import org.junit.Assert.assertEquals
import org.junit.Test

class NewFilmsSixthTitleTest {

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", NewFilmsSixthTitle.line("", "Тяжёлый люкс"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(
            "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом · Руки Вверх! 2",
            NewFilmsSixthTitle.line(
                "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом · Руки Вверх! 2",
                "",
            ),
        )
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(
            "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом · Руки Вверх! 2",
            NewFilmsSixthTitle.line(
                "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом · Руки Вверх! 2",
                "   ",
            ),
        )
    }

    @Test
    fun sixthTitleIsAppended() {
        assertEquals(
            "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом · Руки Вверх! 2 · Тяжёлый люкс",
            NewFilmsSixthTitle.line(
                "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом · Руки Вверх! 2",
                "Тяжёлый люкс",
            ),
        )
    }
}
