package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tvtorrentplayer.tv.series.EpisodeRowProgress
import org.tvtorrentplayer.tv.series.EpisodeWatchMark
import org.tvtorrentplayer.tv.series.WatchPoint

class DetailsWatchUiTest {
    @Test
    fun playAfterTheEndRestartsWithoutJumpingBackFromAnUnfinishedMovie() {
        assertEquals(0L, DetailsWatchUi.filmResumeMs(90_029, 90_026, false))
        assertEquals(0L, DetailsWatchUi.filmResumeMs(89_999, 90_000, false))
        assertEquals(80_000L, DetailsWatchUi.filmResumeMs(80_000, 90_000, false))
        assertEquals(80_000L, DetailsWatchUi.filmResumeMs(80_000, null, false))
        assertEquals(0L, DetailsWatchUi.filmResumeMs(80_000, 90_000, true))
    }

    @Test
    fun restartShowsForAnySavedPositionIncludingAFinishedFilm() {
        assertFalse(DetailsWatchUi.showRestart(null))
        assertFalse(DetailsWatchUi.showRestart(0L))
        assertTrue(DetailsWatchUi.showRestart(20 * 60_000L))
        assertTrue(DetailsWatchUi.showRestart(105_000L))
    }

    @Test
    fun playResumesTheSavedPositionAndRestartStartsAtZero() {
        assertEquals(20 * 60_000L, DetailsWatchUi.resumeMs(20 * 60_000L, fromStart = false))
        assertEquals(105_000L, DetailsWatchUi.resumeMs(105_000L, fromStart = false))
        assertEquals(0L, DetailsWatchUi.resumeMs(20 * 60_000L, fromStart = true))
        assertEquals(0L, DetailsWatchUi.resumeMs(null, fromStart = false))
    }

    @Test
    fun barFollowsTheStoppedPositionNotTheDownloadedByte() {
        val scrubbed = WatchPoint(
            positionMs = 10 * 60_000L,
            durationMs = 40 * 60_000L,
            updatedAtMs = 5L,
            playbackByte = 1_400_000_000L,
            fileSizeBytes = 1_500_000_000L,
        )
        val ui = DetailsWatchUi.bar(scrubbed)
        assertEquals(EpisodeWatchMark.PARTIAL, ui.mark)
        assertEquals(250, ui.barPermille)
        assertEquals(EpisodeRowProgress.ui(scrubbed).barPermille, ui.barPermille)
    }

    @Test
    fun resumeByteStaysWithTheReleaseThatSavedIt() {
        assertEquals(
            80L,
            DetailsWatchUi.resumeByte("same", "same", 80L, resumeMs = 1_000L),
        )
        assertEquals(
            0L,
            DetailsWatchUi.resumeByte("other", "same", 80L, resumeMs = 1_000L),
        )
        assertEquals(0L, DetailsWatchUi.resumeByte("same", "same", 80L, resumeMs = 0L))
        assertEquals(40L, DetailsWatchUi.ownResumeByte(40L, resumeMs = 2_000L))
        assertEquals(0L, DetailsWatchUi.ownResumeByte(40L, resumeMs = 0L))
    }
}
