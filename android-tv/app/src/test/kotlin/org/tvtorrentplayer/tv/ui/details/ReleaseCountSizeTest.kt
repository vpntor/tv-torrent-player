package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseCountSizeTest {

    @Test
    fun blankSizeReturnsTheHeading() {
        assertEquals(
            "Releases · 3",
            ReleaseCountSize.line("Releases · 3", ""),
        )
    }

    @Test
    fun whitespaceSizeReturnsTheHeading() {
        assertEquals(
            "Releases · 3",
            ReleaseCountSize.line("Releases · 3", "   "),
        )
    }

    @Test
    fun sizeFollowsTheReleaseCount() {
        assertEquals(
            "Releases · 3 · 2.75 GB",
            ReleaseCountSize.line("Releases · 3", "2.75 GB"),
        )
    }
}
