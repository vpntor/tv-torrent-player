package org.tvtorrentplayer.tv.ui.browse

import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarkTabLabelTest {

    @Test
    fun zeroCountLeavesTheTab() {
        assertEquals("Bookmarks", BookmarkTabLabel.line("Bookmarks", 0))
    }

    @Test
    fun negativeCountLeavesTheTab() {
        assertEquals("Bookmarks", BookmarkTabLabel.line("Bookmarks", -1))
    }

    @Test
    fun twoSavedFilmsAppendsTheCount() {
        assertEquals("Bookmarks · 2", BookmarkTabLabel.line("Bookmarks", 2))
    }
}
