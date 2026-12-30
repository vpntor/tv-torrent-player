package org.tvtorrentplayer.tv.ui.bookmarks

import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarkRowHeadingTest {

    @Test
    fun negativeSeedersReturnsEmpty() {
        assertEquals("", BookmarkRowHeading.line(-1, "1138 seeders"))
    }

    @Test
    fun blankFormattedReturnsEmpty() {
        assertEquals("", BookmarkRowHeading.line(1138, ""))
    }

    @Test
    fun whitespaceFormattedReturnsEmpty() {
        assertEquals("", BookmarkRowHeading.line(1138, "   "))
    }

    @Test
    fun formattedSeedersAreReturned() {
        assertEquals("1138 seeders", BookmarkRowHeading.line(1138, "1138 seeders"))
    }
}
