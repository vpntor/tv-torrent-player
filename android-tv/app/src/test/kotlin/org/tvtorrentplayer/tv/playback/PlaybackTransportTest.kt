package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackTransportTest {

    @Test
    fun clockShowsMinutesUntilAnHour() {
        assertEquals("0:00", PlaybackTransport.formatClock(0))
        assertEquals("1:05", PlaybackTransport.formatClock(65_400))
        assertEquals("12:09", PlaybackTransport.formatClock(729_900))
    }

    @Test
    fun clockShowsHoursOncePastAnHour() {
        assertEquals("1:02:03", PlaybackTransport.formatClock(3_723_000))
    }

    @Test
    fun clockLineKeepsElapsedOnlyWhenDurationIsUnknown() {
        assertEquals("1:05 / 12:09", PlaybackTransport.clockText(65_000, 729_000))
        assertEquals("1:05", PlaybackTransport.clockText(65_000, 0))
        assertEquals("1:05", PlaybackTransport.clockText(65_000, -1))
    }

    @Test
    fun progressUsesTheKnownDuration() {
        assertEquals(250, PlaybackTransport.progressPermille(25_000, 100_000))
        assertEquals(0, PlaybackTransport.progressPermille(10, 0))
        assertEquals(1000, PlaybackTransport.progressPermille(200_000, 100_000))
    }

    @Test
    fun filmClockLeavesASingleFileAlone() {
        val clock = PlaybackTransport.filmClock(
            fileSizes = listOf(1_000_000L),
            windowIndex = 0,
            windowPositionMs = 42_000L,
            windowDurationMs = 1_362_000L,
        )
        assertEquals(42_000L, clock.positionMs)
        assertEquals(1_362_000L, clock.durationMs)
    }

    @Test
    fun filmClockSpansEveryVobBySize() {
        val first = 1_073_739_776L
        val sizes = listOf(first, first, first, first, first, 5_537_075_200L - 5 * first)
        val clock = PlaybackTransport.filmClock(
            fileSizes = sizes,
            windowIndex = 0,
            windowPositionMs = 42_000L,
            windowDurationMs = 1_362_000L,
        )
        assertEquals(42_000L, clock.positionMs)
        val expected = sizes.sumOf { size -> 1_362_000L * size / first }
        assertEquals(expected, clock.durationMs)
        assertTrue(clock.durationMs > 1_362_000L * 4)
    }

    @Test
    fun filmClockAddsTheFilesAlreadyFinished() {
        val clock = PlaybackTransport.filmClock(
            fileSizes = listOf(100L, 300L),
            windowIndex = 1,
            windowPositionMs = 250L,
            windowDurationMs = 3_000L,
        )
        assertEquals(1_250L, clock.positionMs)
        assertEquals(4_000L, clock.durationMs)
    }

    @Test
    fun filmClockKeepsTheWindowWhenDurationIsUnknown() {
        val clock = PlaybackTransport.filmClock(
            fileSizes = listOf(100L, 100L),
            windowIndex = 0,
            windowPositionMs = 12_000L,
            windowDurationMs = 0L,
        )
        assertEquals(12_000L, clock.positionMs)
        assertEquals(0L, clock.durationMs)
    }

    @Test
    fun barStaysWhilePausedAndBrieflyAfterResume() {
        assertTrue(PlaybackTransport.visible(playbackReady = true, paused = true, elapsedSinceResumeMs = null))
        assertTrue(PlaybackTransport.visible(playbackReady = true, paused = false, elapsedSinceResumeMs = 500))
        assertFalse(
            PlaybackTransport.visible(
                playbackReady = true,
                paused = false,
                elapsedSinceResumeMs = PlaybackTransport.HIDE_AFTER_RESUME_MS,
            ),
        )
        assertFalse(PlaybackTransport.visible(playbackReady = false, paused = true, elapsedSinceResumeMs = null))
        assertFalse(PlaybackTransport.visible(playbackReady = true, paused = false, elapsedSinceResumeMs = null))
    }
}
