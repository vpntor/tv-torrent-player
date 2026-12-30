package org.tvtorrentplayer.tv.ui.newfilms

import org.junit.Assert.assertEquals
import org.junit.Test

class NewFilmsEighthTitleTest {

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", NewFilmsEighthTitle.line("", "Проект «Конец света»"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(
            "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом · Руки Вверх! 2 · Тяжёлый люкс · Всё ещё женщина",
            NewFilmsEighthTitle.line(
                "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом · Руки Вверх! 2 · Тяжёлый люкс · Всё ещё женщина",
                "",
            ),
        )
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(
            "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом · Руки Вверх! 2 · Тяжёлый люкс · Всё ещё женщина",
            NewFilmsEighthTitle.line(
                "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом · Руки Вверх! 2 · Тяжёлый люкс · Всё ещё женщина",
                "   ",
            ),
        )
    }

    @Test
    fun eighthTitleIsAppended() {
        assertEquals(
            "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом · Руки Вверх! 2 · Тяжёлый люкс · Всё ещё женщина · Проект «Конец света»",
            NewFilmsEighthTitle.line(
                "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом · Руки Вверх! 2 · Тяжёлый люкс · Всё ещё женщина",
                "Проект «Конец света»",
            ),
        )
    }
}
