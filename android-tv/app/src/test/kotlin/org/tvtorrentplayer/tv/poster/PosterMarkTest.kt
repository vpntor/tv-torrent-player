package org.tvtorrentplayer.tv.poster

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PosterMarkTest {

    @Test
    fun twoLettersFromTheShortTitle() {
        assertEquals("МА", PosterMark.letters("Матрица (1999)"))
        assertEquals("НА", PosterMark.letters("Начало (2010)"))
        assertEquals("МО", PosterMark.letters("Морской бой"))
        assertEquals("IN", PosterMark.letters("Inception"))
        assertEquals("КО", PosterMark.letters("2001 год: Космическая одиссея (1968)"))
        assertEquals("ГО", PosterMark.letters("Годзилла (1954)"))
    }

    @Test
    fun blankOrNumberOnlyTitleHasNoLetters() {
        assertEquals("", PosterMark.letters(""))
        assertEquals("", PosterMark.letters("   "))
        assertEquals("", PosterMark.letters("1999"))
    }

    @Test
    fun sameTitleKeepsTheSameWash() {
        val first = PosterMark.background("Матрица (1999)")
        val again = PosterMark.background("Матрица")
        assertEquals(first, again)
        assertTrue(first in PosterMark.backgrounds)
        assertTrue(PosterMark.background("Начало (2010)") in PosterMark.backgrounds)
    }
}
