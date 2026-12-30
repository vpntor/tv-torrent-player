package org.tvtorrentplayer.tv.ui.bookmarks

import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarkRemoveLabelTest {

    @Test
    fun blankTitleLeavesRemove() {
        assertEquals("Remove", BookmarkRemoveLabel.line("Remove", ""))
    }

    @Test
    fun whitespaceTitleLeavesRemove() {
        assertEquals("Remove", BookmarkRemoveLabel.line("Remove", "   "))
    }

    @Test
    fun realTitleAppendsTheFilm() {
        assertEquals("Remove · The Matrix", BookmarkRemoveLabel.line("Remove", "The Matrix"))
    }
}
