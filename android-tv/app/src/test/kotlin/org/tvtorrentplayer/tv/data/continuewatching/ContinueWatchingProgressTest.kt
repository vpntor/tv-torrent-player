package org.tvtorrentplayer.tv.data.continuewatching

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContinueWatchingProgressTest {

    @Test
    fun lineKeepsTheClockAndAddsAPercent() {
        assertNull(ContinueWatchingProgress.line(null, 9))
        assertNull(ContinueWatchingProgress.line("  ", 9))
        assertEquals("12:40 / 2:16:00", ContinueWatchingProgress.line("12:40 / 2:16:00", null))
        assertEquals(
            "12:40 / 2:16:00 · 9%",
            ContinueWatchingProgress.line("12:40 / 2:16:00", 9),
        )
        assertEquals(
            "12:40 / 2:16:00 · 100%",
            ContinueWatchingProgress.line("12:40 / 2:16:00", 100),
        )
        assertEquals("12:40 / 2:16:00", ContinueWatchingProgress.line("12:40 / 2:16:00", -1))
    }
}
