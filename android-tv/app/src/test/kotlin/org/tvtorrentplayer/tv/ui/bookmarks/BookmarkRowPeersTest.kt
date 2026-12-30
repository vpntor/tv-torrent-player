package org.tvtorrentplayer.tv.ui.bookmarks

import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarkRowPeersTest {

    @Test
    fun blankWithLeechersReturnsSeedersLine() {
        assertEquals("1138 seeders", BookmarkRowPeers.line("1138 seeders", ""))
    }

    @Test
    fun whitespaceWithLeechersReturnsSeedersLine() {
        assertEquals("1138 seeders", BookmarkRowPeers.line("1138 seeders", "   "))
    }

    @Test
    fun nonBlankWithLeechersIsReturned() {
        assertEquals(
            "1138 seeders · 38 leechers",
            BookmarkRowPeers.line("1138 seeders", "1138 seeders · 38 leechers"),
        )
    }
}
