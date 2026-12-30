package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class CwSecondFilmTest {

    private val heading = "Continue watching · 9 · 4% · Собачьи звёзды (2026)"

    @Test
    fun blankHeadingIsUnchanged() {
        assertEquals("", CwSecondFilm.line("", "Матрица (1999)"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(heading, CwSecondFilm.line(heading, ""))
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(heading, CwSecondFilm.line(heading, "   "))
    }

    @Test
    fun secondFilmTitleIsAppended() {
        assertEquals(
            "Continue watching · 9 · 4% · Собачьи звёзды (2026) · Матрица (1999)",
            CwSecondFilm.line(heading, "Матрица (1999)"),
        )
    }
}
