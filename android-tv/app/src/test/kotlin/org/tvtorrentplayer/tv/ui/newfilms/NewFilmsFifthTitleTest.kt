package org.tvtorrentplayer.tv.ui.newfilms

import org.junit.Assert.assertEquals
import org.junit.Test

class NewFilmsFifthTitleTest {

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", NewFilmsFifthTitle.line("", "Руки Вверх! 2"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(
            "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом",
            NewFilmsFifthTitle.line("Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом", ""),
        )
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(
            "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом",
            NewFilmsFifthTitle.line("Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом", "   "),
        )
    }

    @Test
    fun fifthTitleIsAppended() {
        assertEquals(
            "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом · Руки Вверх! 2",
            NewFilmsFifthTitle.line(
                "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом",
                "Руки Вверх! 2",
            ),
        )
    }
}
