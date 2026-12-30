package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackWaitTest {
    private val fileSize = 3_900_000L * 8220L

    @Test
    fun terminatorNumbersDoNotFitInOneGib() {
        val decision = PlaybackWait.evaluate(
            durationSeconds = 8220L,
            fileSize = fileSize,
            playByte = 0L,
            rateBytesPerSec = 2_500_000L,
            aheadBudget = 1024L * 1024L * 1024L,
        )
        assertEquals(PlaybackWait.Kind.DoesNotFit, decision.kind)
        assertEquals(4603L, decision.waitSeconds)
        assertEquals(11_508_000_000L, decision.stockpileBytes)
    }

    @Test
    fun sameNumbersCountDownWhenTheBudgetHoldsTheStockpile() {
        val decision = PlaybackWait.evaluate(
            durationSeconds = 8220L,
            fileSize = fileSize,
            playByte = 0L,
            rateBytesPerSec = 2_500_000L,
            aheadBudget = fileSize,
        )
        assertEquals(PlaybackWait.Kind.Countdown, decision.kind)
        assertEquals(4603L, decision.waitSeconds)
        assertEquals(11_508_000_000L, decision.stockpileBytes)
    }

    @Test
    fun rateAtLeastBitrateMeansReady() {
        val decision = PlaybackWait.evaluate(
            durationSeconds = 8220L,
            fileSize = fileSize,
            playByte = 0L,
            rateBytesPerSec = 3_900_000L,
            aheadBudget = 1024L * 1024L * 1024L,
        )
        assertEquals(PlaybackWait.Kind.Ready, decision.kind)
        assertEquals(0L, decision.waitSeconds)
        assertEquals(0L, decision.stockpileBytes)
    }

    @Test
    fun unknownDurationHasNoWait() {
        val decision = PlaybackWait.evaluate(
            durationSeconds = null,
            fileSize = fileSize,
            playByte = 0L,
            rateBytesPerSec = 2_500_000L,
            aheadBudget = fileSize,
        )
        assertEquals(PlaybackWait.Kind.UnknownTiming, decision.kind)
        assertEquals(0L, decision.waitSeconds)
    }

    @Test
    fun midFileUsesHalfTheDuration() {
        val playByte = fileSize / 2L
        assertEquals(4110L, PlaybackWait.remainingSeconds(8220L, fileSize, playByte))
        val decision = PlaybackWait.evaluate(
            durationSeconds = 8220L,
            fileSize = fileSize,
            playByte = playByte,
            rateBytesPerSec = 2_500_000L,
            aheadBudget = fileSize,
        )
        assertEquals(PlaybackWait.Kind.Countdown, decision.kind)
        assertEquals(2301L, decision.waitSeconds)
        assertEquals(5_754_000_000L, decision.stockpileBytes)
    }

    @Test
    fun zeroRateDoesNotFit() {
        val decision = PlaybackWait.evaluate(
            durationSeconds = 8220L,
            fileSize = fileSize,
            playByte = 0L,
            rateBytesPerSec = 0L,
            aheadBudget = fileSize,
        )
        assertEquals(PlaybackWait.Kind.DoesNotFit, decision.kind)
    }

    @Test
    fun liveRateStandsWhileTheWindowIsStillFilling() {
        val held = PlaybackWait.holdRate(
            liveAverage = 100L,
            heldAverage = 500L,
            downloadedBytes = 100L,
            wantedBytes = 5_000L,
            aheadBudget = 1_000L,
        )
        assertEquals(100L, held.rateBytesPerSec)
        assertEquals(null, held.heldBytesPerSec)
    }

    @Test
    fun fullWindowFreezesTheRateFromThePollWhereItFilled() {
        val first = PlaybackWait.holdRate(
            liveAverage = 400L,
            heldAverage = null,
            downloadedBytes = 1_000L,
            wantedBytes = 5_000L,
            aheadBudget = 1_000L,
        )
        assertEquals(400L, first.rateBytesPerSec)
        val later = PlaybackWait.holdRate(
            liveAverage = 0L,
            heldAverage = first.heldBytesPerSec,
            downloadedBytes = 1_000L,
            wantedBytes = 5_000L,
            aheadBudget = 1_000L,
        )
        assertEquals(400L, later.rateBytesPerSec)
    }

    @Test
    fun countdownShrinksByBytesAlreadyOnDisk() {
        assertEquals(
            4603L,
            PlaybackWait.remainingWaitSeconds(11_508_000_000L, 0L, 2_500_000L),
        )
        assertEquals(
            2301L,
            PlaybackWait.remainingWaitSeconds(11_508_000_000L, 5_754_000_000L, 2_500_000L),
        )
        assertEquals(
            0L,
            PlaybackWait.remainingWaitSeconds(11_508_000_000L, 11_508_000_000L, 2_500_000L),
        )
    }

    @Test
    fun fullWindowIsNotAFinishedFilm() {
        assertEquals(false, PlaybackWait.remainderIsLocal(1_000L, 5_000L, 0L))
        assertEquals(true, PlaybackWait.remainderIsLocal(5_000L, 5_000L, 0L))
        assertEquals(true, PlaybackWait.remainderIsLocal(60L, 100L, 40L))
        assertEquals(false, PlaybackWait.remainderIsLocal(59L, 100L, 40L))
    }

    @Test
    fun waitClockRoundsTheTerminatorMinuteUpAndNeverShowsZero() {
        assertEquals("01:17", PlaybackWait.formatWaitClock(4603L))
        assertEquals("00:01", PlaybackWait.formatWaitClock(59L))
        assertEquals("00:02", PlaybackWait.formatWaitClock(90L))
        assertEquals("00:00", PlaybackWait.formatWaitClock(0L))
    }

    @Test
    fun finishedFileKeepsTheSwarmSpeed() {
        val held = PlaybackWait.holdRate(
            liveAverage = 0L,
            heldAverage = 800L,
            downloadedBytes = 5_000L,
            wantedBytes = 5_000L,
            aheadBudget = 20_000L,
        )
        assertEquals(800L, held.rateBytesPerSec)
    }

    @Test fun parseFirstVerifiedHeaderWithoutWaitingForTheProbe() {
        assertEquals(true, PlaybackWait.canPrepare(true, 0L, 0, false))
        assertEquals(false, PlaybackWait.canPrepare(false, 0L, 1, false))
        assertEquals(false, PlaybackWait.canPrepare(false, 0L, 0, true))
        assertEquals(true, PlaybackWait.canPrepare(false, 1000L, 0, true))
        assertEquals(true, PlaybackWait.canPrepare(false, 0L, 1, true))
    }

    @Test fun aReadyQueueDoesNotWaitMinutesForAnExtraDiskReserve() {
        assertEquals(8L, PlaybackWait.extraWaitSeconds(120L, 0L, 10_000, false))
        assertEquals(1L, PlaybackWait.extraWaitSeconds(15L, 7_999L, 10_000, false))
        assertEquals(0L, PlaybackWait.extraWaitSeconds(120L, 8_000L, 10_000, false))
        assertEquals(0L, PlaybackWait.extraWaitSeconds(120L, 50L, 20_000, false))
        assertEquals(0L, PlaybackWait.extraWaitSeconds(0L, 0L, 10_000, false))
        assertEquals(2L, PlaybackWait.extraWaitSeconds(2L, 0L, 10_000, true))
        assertEquals(30L, PlaybackWait.extraWaitSeconds(180L, 0L, 10_000, true))
    }

    @Test fun aBlockingIndexReadGetsPriorityWithoutSlidingThePlayheadToEndOfFile() {
        assertEquals(0, PlaybackPieceOrder.readDeadlineMs(picture = false, start = 100_000_000L, length = 1710L))
        assertEquals(0, PlaybackPieceOrder.readDeadlineMs(picture = true, start = 0L, length = 500_000_000L))
        assertEquals(PlaybackPieceOrder.EDGE_DEADLINE_MS,
            PlaybackPieceOrder.readDeadlineMs(picture = false, start = 0L, length = 100_000L))
        assertEquals(PlaybackPieceOrder.EDGE_DEADLINE_MS, PlaybackPieceOrder.deadlineMs(55, atFileEdge = true))
    }
}
