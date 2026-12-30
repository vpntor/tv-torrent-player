package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackCheckpointTest {
    @Test
    fun errorThenRetrySeeksToTheSavedPosition() {
        val minute20 = 20 * 60_000L
        val kept = PlaybackCheckpoint.positionToKeep(
            previousMs = minute20,
            incomingMs = 0L,
            acceptRewind = false,
        )
        assertEquals(minute20, kept)
        assertEquals(minute20, PlaybackCheckpoint.retrySeekMs(intentResumeMs = 0L, checkpointMs = kept))
    }

    @Test
    fun retryOfASavedMidEpisodeDoesNotRestartAtZero() {
        val savedDuringStrangerThings = 1_766_089L
        assertEquals(
            savedDuringStrangerThings,
            PlaybackCheckpoint.retrySeekMs(intentResumeMs = 0L, checkpointMs = savedDuringStrangerThings),
        )
    }

    @Test
    fun retryWithoutACheckpointStaysOnTheIntentTime() {
        assertEquals(0L, PlaybackCheckpoint.retrySeekMs(intentResumeMs = 0L, checkpointMs = 0L))
        assertEquals(4_000L, PlaybackCheckpoint.retrySeekMs(intentResumeMs = 4_000L, checkpointMs = 0L))
    }

    @Test
    fun checkpointIsDueAgainAfterFiveSeconds() {
        assertFalse(PlaybackCheckpoint.due(nowMs = 4_000L, lastSavedAtMs = 1_000L, positionMs = 20_000L))
        assertTrue(PlaybackCheckpoint.due(nowMs = 6_000L, lastSavedAtMs = 1_000L, positionMs = 20_000L))
    }

    @Test
    fun restartClearsTheClockUntilThePictureMovesOn() {
        assertEquals(0L, PlaybackCheckpoint.positionAfterRestart())
        assertTrue(PlaybackCheckpoint.stillAtRestart(seekLanded = false, liveMs = 20 * 60_000L))
        assertTrue(PlaybackCheckpoint.stillAtRestart(seekLanded = true, liveMs = 0L))
        assertTrue(PlaybackCheckpoint.stillAtRestart(seekLanded = true, liveMs = null))
        assertFalse(PlaybackCheckpoint.stillAtRestart(seekLanded = true, liveMs = 2_000L))
    }

    @Test
    fun farSeekTargetSurvivesAPlayerResetToZero() {
        val far = 18 * 60_000L
        val kept = PlaybackCheckpoint.positionToKeep(far, 0L, acceptRewind = true)
        assertEquals(far, kept)
        assertEquals(10_000L, PlaybackCheckpoint.positionToKeep(10_000L, 0L, acceptRewind = true))
        assertEquals(far, PlaybackCheckpoint.retrySeekMs(intentResumeMs = 0L, checkpointMs = kept))
    }

    @Test
    fun shorterDurationDoesNotReplaceTheEpisodeRuntime() {
        val full = 22 * 60_000L
        val snapped = 20 * 60_000L
        assertEquals(full, PlaybackCheckpoint.durationToKeep(full, snapped))
    }
}
