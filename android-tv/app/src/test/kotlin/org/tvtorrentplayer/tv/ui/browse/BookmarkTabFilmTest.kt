package org.tvtorrentplayer.tv.ui.browse

import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarkTabFilmTest {

    @Test
    fun blankTitleReturnsTheHeading() {
        assertEquals("Bookmarks · 2", BookmarkTabFilm.line("Bookmarks · 2", ""))
    }

    @Test
    fun whitespaceTitleReturnsTheHeading() {
        assertEquals("Bookmarks · 2", BookmarkTabFilm.line("Bookmarks · 2", "   "))
    }

    @Test
    fun realTitleAppendsAfterAMiddleDot() {
        assertEquals(
            "Bookmarks · 2 · Проект «Конец света»",
            BookmarkTabFilm.line("Bookmarks · 2", "Проект «Конец света»"),
        )
    }
}
