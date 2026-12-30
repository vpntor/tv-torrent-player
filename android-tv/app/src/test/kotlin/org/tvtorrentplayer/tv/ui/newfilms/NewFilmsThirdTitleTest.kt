package org.tvtorrentplayer.tv.ui.newfilms

import org.junit.Assert.assertEquals
import org.junit.Test

class NewFilmsThirdTitleTest {

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", NewFilmsThirdTitle.line("", "Точка кипения"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(
            "Films 2026 · 41 · Одиссея · Зверь",
            NewFilmsThirdTitle.line("Films 2026 · 41 · Одиссея · Зверь", ""),
        )
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(
            "Films 2026 · 41 · Одиссея · Зверь",
            NewFilmsThirdTitle.line("Films 2026 · 41 · Одиссея · Зверь", "   "),
        )
    }

    @Test
    fun thirdTitleIsAppended() {
        assertEquals(
            "Films 2026 · 41 · Одиссея · Зверь · Точка кипения",
            NewFilmsThirdTitle.line("Films 2026 · 41 · Одиссея · Зверь", "Точка кипения"),
        )
    }
}
