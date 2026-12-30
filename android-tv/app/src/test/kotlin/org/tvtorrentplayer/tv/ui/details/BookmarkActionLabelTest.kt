package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarkActionLabelTest {

    @Test
    fun blankTitleLeavesTheAction() {
        assertEquals("Bookmark", BookmarkActionLabel.line("Bookmark", ""))
    }

    @Test
    fun whitespaceTitleLeavesTheAction() {
        assertEquals("Bookmark", BookmarkActionLabel.line("Bookmark", "   "))
    }

    @Test
    fun realTitleAppendsTheFilm() {
        assertEquals("Bookmark · The Matrix", BookmarkActionLabel.line("Bookmark", "The Matrix"))
    }
}
