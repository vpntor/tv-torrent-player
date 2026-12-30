package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class CwThirdFilmTest {

    private val heading = "Continue watching · 9 · 4% · Собачьи звёзды (2026) · Матрица (1999)"

    @Test
    fun blankHeadingIsUnchanged() {
        assertEquals("", CwThirdFilm.line("", "Начало (2010)"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(heading, CwThirdFilm.line(heading, ""))
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(heading, CwThirdFilm.line(heading, "   "))
    }

    @Test
    fun thirdFilmTitleIsAppended() {
        assertEquals(
            "Continue watching · 9 · 4% · Собачьи звёзды (2026) · Матрица (1999) · Начало (2010)",
            CwThirdFilm.line(heading, "Начало (2010)"),
        )
    }
}
