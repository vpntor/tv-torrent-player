package org.tvtorrentplayer.tv.ui.newfilms

import org.junit.Assert.assertEquals
import org.junit.Test

class NewFilmsSecondTitleTest {

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(
            "Films 2026 · 41 · Одиссея",
            NewFilmsSecondTitle.line("Films 2026 · 41 · Одиссея", ""),
        )
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(
            "Films 2026 · 41 · Одиссея",
            NewFilmsSecondTitle.line("Films 2026 · 41 · Одиссея", "   "),
        )
    }

    @Test
    fun secondTitleIsAppended() {
        assertEquals(
            "Films 2026 · 41 · Одиссея · Зверь",
            NewFilmsSecondTitle.line("Films 2026 · 41 · Одиссея", "Зверь"),
        )
    }
}
