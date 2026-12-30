package org.tvtorrentplayer.tv.trailer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrailerQueryTest {

    @Test
    fun imdbIdIsUsedEvenWhenASeasonFollows() {
        val target = TrailerQuery.target("tt0133093|S01", "Матрица", 1999)
        assertEquals(TrailerTarget.Imdb("tt0133093"), target)
    }

    @Test
    fun titleAndYearStayTogether() {
        val target = TrailerQuery.target("одиссея|2026", "", null)
        assertEquals(TrailerTarget.TitleYear("одиссея", 2026), target)
    }

    @Test
    fun ungroupedFilmIsSkipped() {
        assertNull(TrailerQuery.target("ungrouped:123", "", null))
    }
}
