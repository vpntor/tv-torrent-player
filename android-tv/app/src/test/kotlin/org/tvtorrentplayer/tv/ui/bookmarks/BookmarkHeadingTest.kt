package org.tvtorrentplayer.tv.ui.bookmarks

import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarkHeadingTest {

    @Test
    fun zeroCountLeavesTheTitle() {
        assertEquals("Bookmarks", BookmarkHeading.line("Bookmarks", 0))
    }

    @Test
    fun positiveCountAppendsTheNumber() {
        assertEquals("Bookmarks · 2", BookmarkHeading.line("Bookmarks", 2))
    }

    @Test
    fun negativeCountLeavesTheTitle() {
        assertEquals("Bookmarks", BookmarkHeading.line("Bookmarks", -1))
    }
}
