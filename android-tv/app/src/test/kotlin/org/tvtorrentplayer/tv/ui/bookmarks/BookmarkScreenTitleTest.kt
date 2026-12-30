package org.tvtorrentplayer.tv.ui.bookmarks

import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarkScreenTitleTest {

    @Test
    fun blankTitleLeavesTheHeading() {
        assertEquals("Bookmarks · 2 · 50", BookmarkScreenTitle.line("Bookmarks · 2 · 50", ""))
    }

    @Test
    fun whitespaceTitleLeavesTheHeading() {
        assertEquals("Bookmarks · 2 · 50", BookmarkScreenTitle.line("Bookmarks · 2 · 50", "   "))
    }

    @Test
    fun realTitleAppendsTheFirstFilm() {
        assertEquals(
            "Bookmarks · 2 · 50 · Проект «Конец света»",
            BookmarkScreenTitle.line("Bookmarks · 2 · 50", "Проект «Конец света»"),
        )
    }
}
