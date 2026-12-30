package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseRowSizeTest {

    @Test
    fun blankSizeReturnsTheTitle() {
        assertEquals("H.264", ReleaseRowSize.line("H.264", ""))
    }

    @Test
    fun whitespaceSizeReturnsTheTitle() {
        assertEquals("H.264", ReleaseRowSize.line("H.264", "   "))
    }

    @Test
    fun sizeFollowsTheDistinction() {
        assertEquals(
            "H.264 · 2.75 GB",
            ReleaseRowSize.line("H.264", "2.75 GB"),
        )
    }
}
