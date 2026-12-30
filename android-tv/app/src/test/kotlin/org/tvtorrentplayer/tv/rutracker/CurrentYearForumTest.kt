package org.tvtorrentplayer.tv.rutracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CurrentYearForumTest {

    @Test
    fun exactYearTitleIsTheSection() {
        val html = """
            <a href="viewforum.php?f=2200">Фильмы 2016-2020</a>
            <a href="viewforum.php?f=1950">Фильмы 2021-2025</a>
            <a href="viewforum.php?f=252">Фильмы 2026</a>
        """.trimIndent()
        assertEquals("252", CurrentYearForum.forumId(html, 2026))
        assertEquals("tracker.php?f=252&o=10&s=2", CurrentYearForum.listingPath("252"))
    }

    @Test
    fun aMissingYearStaysEmpty() {
        val html = """<a href="viewforum.php?f=1950">Фильмы 2021-2025</a>"""
        assertNull(CurrentYearForum.forumId(html, 2026))
        assertNull(CurrentYearForum.forumId("", 2026))
    }

    @Test
    fun year2026UsesTheExactForum() {
        val found = CurrentYearForum.match(YEAR_INDEX, 2026)
        assertEquals("252", found?.forumId)
        assertEquals(true, found?.singleYear)
        assertEquals("tracker.php?f=252&o=10&s=2", CurrentYearForum.listingPath(found!!, 2026))
    }

    @Test
    fun year2025UsesTheRangeForumThatContainsIt() {
        val found = CurrentYearForum.match(YEAR_INDEX, 2025)
        assertEquals("1950", found?.forumId)
        assertEquals(false, found?.singleYear)
        assertEquals(
            "tracker.php?f=1950&nm=2025&o=10&s=2",
            CurrentYearForum.listingPath(found!!, 2025),
        )
    }

    @Test
    fun aYearWithNoForumStaysEmpty() {
        assertNull(CurrentYearForum.match(YEAR_INDEX, 2027))
        assertNull(CurrentYearForum.forumId(YEAR_INDEX, 2030))
    }

    @Test
    fun anOlderYearUsesTheNarrowestContainingRange() {
        val html = """
            <a href="viewforum.php?f=2200">Фильмы 2016-2020</a>
            <a href="viewforum.php?f=900">Фильмы 2016-2030</a>
            <a href="viewforum.php?f=1950">Фильмы 2021-2025</a>
        """.trimIndent()
        assertEquals("2200", CurrentYearForum.forumId(html, 2018))
        assertEquals("1950", CurrentYearForum.forumId(html, 2024))
    }

    private companion object {
        val YEAR_INDEX = """
            <a href="viewforum.php?f=22">Наше кино</a>
            <a href="viewforum.php?f=2200">Фильмы 2016-2020</a>
            <a href="viewforum.php?f=1950">Фильмы 2021-2025</a>
            <a href="viewforum.php?f=252">Фильмы 2026</a>
            <a href="viewforum.php?f=1997">NBA / NCAA (2010-2026 гг.)</a>
        """.trimIndent()
    }
}
