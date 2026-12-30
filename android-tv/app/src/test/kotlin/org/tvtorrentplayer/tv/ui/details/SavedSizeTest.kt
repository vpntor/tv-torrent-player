package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Test

class SavedSizeTest {

    @Test
    fun blankSizeReturnsTheHeading() {
        assertEquals(
            "Одиссея (2026) · Saved",
            SavedSize.line("Одиссея (2026) · Saved", ""),
        )
    }

    @Test
    fun whitespaceSizeReturnsTheHeading() {
        assertEquals(
            "Одиссея (2026) · Saved",
            SavedSize.line("Одиссея (2026) · Saved", "   "),
        )
    }

    @Test
    fun sizeFollowsTheSavedTitle() {
        assertEquals(
            "Одиссея (2026) · Saved · 2.75 GB",
            SavedSize.line("Одиссея (2026) · Saved", "2.75 GB"),
        )
    }
}
