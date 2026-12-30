package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class PopularSecondTitleTest {

    private val heading = "Popular · 29 · 17 · Зверь"

    @Test
    fun blankHeadingIsReturned() {
        assertEquals("", PopularSecondTitle.line("", "Точка кипения"))
    }

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(heading, PopularSecondTitle.line(heading, ""))
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(heading, PopularSecondTitle.line(heading, "   "))
    }

    @Test
    fun secondFilmIsAppended() {
        assertEquals(
            "Popular · 29 · 17 · Зверь · Точка кипения",
            PopularSecondTitle.line(heading, "Точка кипения"),
        )
    }
}
