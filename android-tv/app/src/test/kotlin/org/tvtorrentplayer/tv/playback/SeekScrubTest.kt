package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekScrubTest {

    @Test
    fun singleTapStepsTenSeconds() {
        val preview = SeekScrub.step(
            SeekScrub.Preview.idle(),
            SeekScrub.Direction.Forward,
            nowMs = 1_000L,
            positionMs = 50_000L,
            durationMs = 40 * 60_000L,
            repeatCount = 0,
        )
        assertEquals(60_000L, preview.targetMs)
        assertFalse(SeekScrub.shouldCommit(preview, 1_500L))
        assertTrue(SeekScrub.shouldCommit(preview, 1_000L + SeekScrub.COMMIT_QUIET_MS))
    }

    @Test
    fun rapidPressesGrowTheStepAndCommitOnce() {
        val duration = 40 * 60_000L
        var preview = SeekScrub.Preview.idle()
        var now = 5_000L
        val commits = ArrayList<Long>()
        repeat(20) {
            preview = SeekScrub.step(
                preview,
                SeekScrub.Direction.Forward,
                now,
                positionMs = 0L,
                durationMs = duration,
                repeatCount = 0,
            )
            if (SeekScrub.shouldCommit(preview, now)) commits.add(preview.targetMs)
            now += 120L
        }
        assertTrue(commits.isEmpty())
        assertTrue(preview.targetMs > 10 * 60_000L)
        assertEquals(SeekScrub.PlayResult.CommitAndPlay, SeekScrub.onPlayKey(SeekScrub.Phase.Scrubbing, SeekScrub.PlayKey.Ok))
        commits.add(preview.targetMs)
        assertEquals(1, commits.size)
        assertTrue(commits.single() > 0L)
    }

    @Test
    fun burstStepsGoFromTenToThirtyToSixty() {
        val duration = 60 * 60_000L
        val first = SeekScrub.step(SeekScrub.Preview.idle(), SeekScrub.Direction.Forward, 0L, 0L, duration, 0)
        val second = SeekScrub.step(first, SeekScrub.Direction.Forward, 200L, 0L, duration, 0)
        val third = SeekScrub.step(second, SeekScrub.Direction.Forward, 400L, 0L, duration, 0)
        assertEquals(10_000L, first.targetMs)
        assertEquals(40_000L, second.targetMs)
        assertEquals(100_000L, third.targetMs)
    }

    @Test
    fun aPauseBetweenTapsStaysOnTenSecondSteps() {
        val duration = 60 * 60_000L
        val first = SeekScrub.step(SeekScrub.Preview.idle(), SeekScrub.Direction.Forward, 0L, 0L, duration, 0)
        val later = SeekScrub.step(first, SeekScrub.Direction.Forward, 2_000L, 0L, duration, 0)
        assertEquals(20_000L, later.targetMs)
    }

    @Test
    fun heldRepeatUsesTheLargeStep() {
        val held = SeekScrub.step(
            SeekScrub.Preview.idle(),
            SeekScrub.Direction.Forward,
            nowMs = 0L,
            positionMs = 0L,
            durationMs = 60 * 60_000L,
            repeatCount = 6,
        )
        assertEquals(60_000L, held.targetMs)
    }

    @Test
    fun forwardStopsAtTheEndAndBackStopsAtZero() {
        val duration = 25_000L
        val end = SeekScrub.step(SeekScrub.Preview.idle(), SeekScrub.Direction.Forward, 0L, 20_000L, duration, 0)
        assertEquals(duration, end.targetMs)
        val start = SeekScrub.step(SeekScrub.Preview.idle(), SeekScrub.Direction.Back, 0L, 5_000L, duration, 0)
        assertEquals(0L, start.targetMs)
    }

    @Test
    fun playWhileBufferingOrFailedDoesNotRestartAtZero() {
        assertEquals(
            SeekScrub.PlayResult.StayAtTarget,
            SeekScrub.onPlayKey(SeekScrub.Phase.Buffering, SeekScrub.PlayKey.Play),
        )
        assertEquals(
            SeekScrub.PlayResult.StayAtTarget,
            SeekScrub.onPlayKey(SeekScrub.Phase.Buffering, SeekScrub.PlayKey.Ok),
        )
        assertEquals(
            SeekScrub.PlayResult.StayAtTarget,
            SeekScrub.onPlayKey(SeekScrub.Phase.Idle, SeekScrub.PlayKey.Play),
        )
        assertEquals(
            SeekScrub.PlayResult.StayAtTarget,
            SeekScrub.onPlayKey(SeekScrub.Phase.Ended, SeekScrub.PlayKey.PlayPause),
        )
        assertEquals(
            SeekScrub.PlayResult.CommitAndPlay,
            SeekScrub.onPlayKey(SeekScrub.Phase.Scrubbing, SeekScrub.PlayKey.Play),
        )
        assertEquals(
            SeekScrub.PlayResult.TogglePause,
            SeekScrub.onPlayKey(SeekScrub.Phase.Ready, SeekScrub.PlayKey.PlayPause),
        )
        assertEquals(
            SeekScrub.PlayResult.TogglePause,
            SeekScrub.onPlayKey(SeekScrub.Phase.Ready, SeekScrub.PlayKey.Ok),
        )
    }
}
