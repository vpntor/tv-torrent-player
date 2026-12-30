package org.tvtorrentplayer.tv.series

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeWatchProgressTest {
    private val season = listOf(
        EpisodeSlot(fileIndex = 1, season = 1, episode = 1),
        EpisodeSlot(fileIndex = 2, season = 1, episode = 2),
        EpisodeSlot(fileIndex = 3, season = 2, episode = 1),
        EpisodeSlot(fileIndex = 4, season = null, episode = 0),
    )

    @Test
    fun remainingTimeAboveFifteenSecondsDoesNotMarkTheEpisodeWatched() {
        val minute20 = 20 * 60_000L
        val runtime = 22 * 60_000L
        assertFalse(EpisodeWatchProgress.isWatched(minute20, runtime))
        val start = EpisodeWatchProgress.nextStart(
            season,
            mapOf(1 to WatchPoint(positionMs = minute20, durationMs = runtime, updatedAtMs = 4L)),
        )
        assertEquals(EpisodeStart(fileIndex = 1, positionMs = minute20), start)
    }

    @Test
    fun wrongShortDurationDoesNotMarkMinuteTwentyWatched() {
        val minute20 = 20 * 60_000L
        assertFalse(EpisodeWatchProgress.isWatched(minute20, 504L))
        assertFalse(
            EpisodeWatchProgress.isWatched(
                positionMs = minute20,
                durationMs = minute20,
                playbackByte = 300L * 1024 * 1024,
                fileSizeBytes = 500L * 1024 * 1024,
            ),
        )
        val start = EpisodeWatchProgress.nextStart(
            season,
            mapOf(
                1 to WatchPoint(
                    positionMs = minute20,
                    durationMs = minute20,
                    updatedAtMs = 8L,
                    playbackByte = 300L * 1024 * 1024,
                    fileSizeBytes = 500L * 1024 * 1024,
                ),
            ),
        )
        assertEquals(EpisodeStart(fileIndex = 1, positionMs = minute20), start)
    }

    @Test
    fun remainingOverFifteenSecondsStaysUnwatchedAndResumes() {
        assertFalse(EpisodeWatchProgress.isWatched(100_000L, 120_000L))
        val start = EpisodeWatchProgress.nextStart(
            season,
            mapOf(2 to WatchPoint(positionMs = 100_000L, durationMs = 120_000L, updatedAtMs = 5L)),
        )
        assertEquals(EpisodeStart(fileIndex = 2, positionMs = 100_000L), start)
    }

    @Test
    fun remainingFifteenSecondsMarksWatchedAndAdvances() {
        assertTrue(EpisodeWatchProgress.isWatched(105_000L, 120_000L))
        assertTrue(EpisodeWatchProgress.isWatched(110_000L, 120_000L))
        val start = EpisodeWatchProgress.nextStart(
            season,
            mapOf(1 to WatchPoint(positionMs = 105_000L, durationMs = 120_000L, updatedAtMs = 9L)),
        )
        assertEquals(EpisodeStart(fileIndex = 2, positionMs = 0L), start)
    }

    @Test
    fun unknownDurationIsNotWatched() {
        assertFalse(EpisodeWatchProgress.isWatched(999_999L, null))
        assertFalse(EpisodeWatchProgress.isWatched(999_999L, 0L))
        val start = EpisodeWatchProgress.nextStart(
            season,
            mapOf(1 to WatchPoint(positionMs = 999_999L, durationMs = null, updatedAtMs = 3L)),
        )
        assertEquals(EpisodeStart(fileIndex = 1, positionMs = 999_999L), start)
    }

    @Test
    fun finishedSeasonAdvancesToTheNextSeasonThenExtras() {
        val watched = WatchPoint(positionMs = 105_000L, durationMs = 120_000L, updatedAtMs = 1L)
        val endOfSeason = EpisodeWatchProgress.nextStart(
            season,
            mapOf(
                1 to watched,
                2 to watched.copy(updatedAtMs = 8L),
            ),
        )
        assertEquals(EpisodeStart(fileIndex = 3, positionMs = 0L), endOfSeason)
        val extras = EpisodeWatchProgress.nextStart(
            season,
            mapOf(
                1 to watched,
                2 to watched,
                3 to watched.copy(updatedAtMs = 12L),
            ),
        )
        assertEquals(EpisodeStart(fileIndex = 4, positionMs = 0L), extras)
    }
}
