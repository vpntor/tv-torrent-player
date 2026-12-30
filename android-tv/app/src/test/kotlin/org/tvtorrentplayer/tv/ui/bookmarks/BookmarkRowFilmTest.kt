package org.tvtorrentplayer.tv.ui.bookmarks

import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarkRowFilmTest {

    private val peers = "1138 seeders · 19 leechers"

    @Test
    fun blankTitleLeavesThePeersLine() {
        assertEquals(peers, BookmarkRowFilm.line(peers, ""))
    }

    @Test
    fun whitespaceTitleLeavesThePeersLine() {
        assertEquals(peers, BookmarkRowFilm.line(peers, "   "))
    }

    @Test
    fun filmTitleIsAppended() {
        assertEquals(
            "1138 seeders · 19 leechers · Проект «Конец света»",
            BookmarkRowFilm.line(peers, "Проект «Конец света»"),
        )
    }
}
