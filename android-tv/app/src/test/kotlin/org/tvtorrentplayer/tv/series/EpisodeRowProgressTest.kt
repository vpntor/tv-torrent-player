package org.tvtorrentplayer.tv.series

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeRowProgressTest {
    @Test
    fun unwatchedPartialAndWatchedMapToTheRow() {
        val none = EpisodeRowProgress.ui(null)
        assertEquals(EpisodeWatchMark.UNWATCHED, none.mark)
        assertEquals(0, none.barPermille)
        assertFalse(none.showCheck)

        val opened = EpisodeRowProgress.ui(point(positionMs = 0L, durationMs = 40 * 60_000L))
        assertEquals(EpisodeWatchMark.UNWATCHED, opened.mark)
        assertEquals(0, opened.barPermille)
        assertFalse(opened.showCheck)

        val partial = EpisodeRowProgress.ui(point(positionMs = 10 * 60_000L, durationMs = 40 * 60_000L))
        assertEquals(EpisodeWatchMark.PARTIAL, partial.mark)
        assertEquals(250, partial.barPermille)
        assertFalse(partial.showCheck)

        val noRuntime = EpisodeRowProgress.ui(point(positionMs = 50_000L, durationMs = null))
        assertEquals(EpisodeWatchMark.PARTIAL, noRuntime.mark)
        assertEquals(EpisodeRowProgress.UNKNOWN_DURATION_PERMILLE, noRuntime.barPermille)
        assertFalse(noRuntime.showCheck)

        val watched = EpisodeRowProgress.ui(point(positionMs = 105_000L, durationMs = 120_000L))
        assertEquals(EpisodeWatchMark.WATCHED, watched.mark)
        assertEquals(EpisodeRowProgress.BAR_MAX, watched.barPermille)
        assertTrue(watched.showCheck)

        val stillOpen = EpisodeRowProgress.ui(point(positionMs = 100_000L, durationMs = 120_000L))
        assertEquals(EpisodeWatchMark.PARTIAL, stillOpen.mark)
        assertTrue(stillOpen.barPermille in 1 until EpisodeRowProgress.BAR_MAX)
        assertFalse(stillOpen.showCheck)
    }

    private fun point(positionMs: Long, durationMs: Long?) = WatchPoint(
        positionMs = positionMs,
        durationMs = durationMs,
        updatedAtMs = 1L,
    )
}
