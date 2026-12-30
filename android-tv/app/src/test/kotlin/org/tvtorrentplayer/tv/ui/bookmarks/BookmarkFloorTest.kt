package org.tvtorrentplayer.tv.ui.bookmarks

import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarkFloorTest {

    @Test
    fun zeroFloorLeavesTheHeading() {
        assertEquals("Bookmarks · 2", BookmarkFloor.line("Bookmarks · 2", 0))
    }

    @Test
    fun negativeFloorLeavesTheHeading() {
        assertEquals("Bookmarks · 2", BookmarkFloor.line("Bookmarks · 2", -1))
    }

    @Test
    fun positiveFloorAppendsTheNumber() {
        assertEquals("Bookmarks · 2 · 50", BookmarkFloor.line("Bookmarks · 2", 50))
    }
}
