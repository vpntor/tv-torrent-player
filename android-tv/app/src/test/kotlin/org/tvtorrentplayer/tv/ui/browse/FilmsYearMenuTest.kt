package org.tvtorrentplayer.tv.ui.browse

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class FilmsYearMenuTest {

    @Test
    fun year2026ListsCurrentThenPrevious() {
        val years = FilmsYearMenu.years(2026)
        assertEquals(2026, years.current)
        assertEquals(2025, years.previous)
        assertEquals("Films 2026", FilmsYearMenu.label("Films", years.current))
        assertEquals("Films 2025", FilmsYearMenu.label("Films", years.previous))
    }

    @Test
    fun year2027ListsCurrentThenPrevious() {
        val years = FilmsYearMenu.years(LocalDate.of(2027, 1, 1))
        assertEquals(2027, years.current)
        assertEquals(2026, years.previous)
        assertEquals("Films 2027", FilmsYearMenu.label("Films", years.current))
        assertEquals("Films 2026", FilmsYearMenu.label("Films", years.previous))
    }
}
