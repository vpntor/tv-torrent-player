package org.tvtorrentplayer.tv.ui.newfilms

import org.junit.Assert.assertEquals
import org.junit.Test

class NewFilmsSeventhTitleTest {

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", NewFilmsSeventhTitle.line("", "Всё ещё женщина"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(
            "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом · Руки Вверх! 2 · Тяжёлый люкс",
            NewFilmsSeventhTitle.line(
                "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом · Руки Вверх! 2 · Тяжёлый люкс",
                "",
            ),
        )
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(
            "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом · Руки Вверх! 2 · Тяжёлый люкс",
            NewFilmsSeventhTitle.line(
                "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом · Руки Вверх! 2 · Тяжёлый люкс",
                "   ",
            ),
        )
    }

    @Test
    fun seventhTitleIsAppended() {
        assertEquals(
            "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом · Руки Вверх! 2 · Тяжёлый люкс · Всё ещё женщина",
            NewFilmsSeventhTitle.line(
                "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом · Руки Вверх! 2 · Тяжёлый люкс",
                "Всё ещё женщина",
            ),
        )
    }
}
