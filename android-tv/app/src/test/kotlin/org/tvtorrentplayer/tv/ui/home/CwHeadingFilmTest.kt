package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class CwHeadingFilmTest {

    private val heading = "Continue watching · 9 · 4%"

    @Test
    fun blankHeadingIsUnchanged() {
        assertEquals("", CwHeadingFilm.line("", "Собачьи звёзды (2026)"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(heading, CwHeadingFilm.line(heading, ""))
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(heading, CwHeadingFilm.line(heading, "   "))
    }

    @Test
    fun firstFilmTitleIsAppended() {
        assertEquals(
            "Continue watching · 9 · 4% · Собачьи звёзды (2026)",
            CwHeadingFilm.line(heading, "Собачьи звёзды (2026)"),
        )
    }
}
