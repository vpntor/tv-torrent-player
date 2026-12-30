package org.tvtorrentplayer.tv.ui.newfilms

import org.junit.Assert.assertEquals
import org.junit.Test

class NewFilmsFourthTitleTest {

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", NewFilmsFourthTitle.line("", "Тайна за углом"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(
            "Films 2026 · 41 · Одиссея · Зверь · Точка кипения",
            NewFilmsFourthTitle.line("Films 2026 · 41 · Одиссея · Зверь · Точка кипения", ""),
        )
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(
            "Films 2026 · 41 · Одиссея · Зверь · Точка кипения",
            NewFilmsFourthTitle.line("Films 2026 · 41 · Одиссея · Зверь · Точка кипения", "   "),
        )
    }

    @Test
    fun fourthTitleIsAppended() {
        assertEquals(
            "Films 2026 · 41 · Одиссея · Зверь · Точка кипения · Тайна за углом",
            NewFilmsFourthTitle.line("Films 2026 · 41 · Одиссея · Зверь · Точка кипения", "Тайна за углом"),
        )
    }
}
