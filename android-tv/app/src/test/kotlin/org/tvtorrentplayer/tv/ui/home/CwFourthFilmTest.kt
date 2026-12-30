package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class CwFourthFilmTest {

    private val heading = "Continue watching · 9 · 4% · Собачьи звёзды (2026) · Матрица (1999) · Начало (2010)"

    @Test
    fun blankHeadingIsUnchanged() {
        assertEquals("", CwFourthFilm.line("", "Интерстеллар (2014)"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(heading, CwFourthFilm.line(heading, ""))
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(heading, CwFourthFilm.line(heading, "   "))
    }

    @Test
    fun fourthFilmTitleIsAppended() {
        assertEquals(
            "Continue watching · 9 · 4% · Собачьи звёзды (2026) · Матрица (1999) · Начало (2010) · Интерстеллар (2014)",
            CwFourthFilm.line(heading, "Интерстеллар (2014)"),
        )
    }
}
