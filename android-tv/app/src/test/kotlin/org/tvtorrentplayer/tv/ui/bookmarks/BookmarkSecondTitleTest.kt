package org.tvtorrentplayer.tv.ui.bookmarks

import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarkSecondTitleTest {

    private val heading = "Bookmarks · 2 · 50 · Проект «Конец света»"

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals(heading, BookmarkSecondTitle.line(heading, ""))
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals(heading, BookmarkSecondTitle.line(heading, "   "))
    }

    @Test
    fun secondFilmIsAppended() {
        assertEquals(
            "Bookmarks · 2 · 50 · Проект «Конец света» · Одиссея",
            BookmarkSecondTitle.line(heading, "Одиссея"),
        )
    }
}
