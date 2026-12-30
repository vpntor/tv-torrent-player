package org.tvtorrentplayer.tv.download

import org.junit.Assert.assertEquals
import org.junit.Test

class TransferMeterTest {
    private val a = LibraryFile(1, "one.mkv", 1000)
    private val b = LibraryFile(4, "two.mkv", 2000)
    private val pack = LibraryEntry("aa", "m", "season", "u", "files", "source", listOf(a, b))
    private val meter = TransferMeter()
    private fun sample(one: Long, two: Long, time: Long = 0, phase: TransferPhase? = null, peers: Int = 1) =
        meter.measure(pack, SaveTarget.USB, TransferSample(
            longArrayOf(0, one, 0, 0, two), 800, 70, peers, false, phase, 43,
        ), time)

    @Test fun rowsUseTheirOwnVerifiedBytesAndNotTheSeasonRate() {
        val initial = sample(0, 0)
        assertEquals(TransferPhase.QUEUED, initial.files.getValue(4).phase)
        val status = sample(400, 200, 2000)
        assertEquals(200L, status.files.getValue(1).rate)
        assertEquals(100L, status.files.getValue(4).rate)
        assertEquals(40, status.files.getValue(1).percent)
        assertEquals(10, status.files.getValue(4).percent)
        assertEquals(20, status.total.percent)
        assertEquals(800L, status.total.rate)
        val remaining = sample(1000, 900, 3000)
        assertEquals(TransferPhase.SAVED, remaining.files.getValue(1).phase)
        assertEquals(0L, remaining.files.getValue(1).rate)
        assertEquals(800L, remaining.files.getValue(4).rate)
    }

    @Test fun slowUsbRetainsOneSampleAndOldRatesDoNotSurviveAPauseOrReopen() {
        sample(10, 50)
        assertEquals(20L, sample(310, 50, 15_000).files.getValue(1).rate)
        val paused = sample(320, 55, 16_000, TransferPhase.PAUSED)
        assertEquals(TransferPhase.PAUSED, paused.files.getValue(1).phase)
        assertEquals(32, paused.files.getValue(1).percent)
        assertEquals(0L, paused.total.rate)
        assertEquals(0L, sample(400, 300, 17_000).files.getValue(1).rate)
        assertEquals(0L, sample(500, 300, 65_000).files.getValue(1).rate)
        assertEquals(TransferPhase.NO_SOURCES, sample(510, 300, 66_000, peers = 0).files.getValue(1).phase)
    }

    @Test fun disconnectDropsTheSmoothedRateImmediatelyAndRetainsProgress() {
        val one = pack.copy(files = listOf(a))
        fun read(at: Long, have: Long, peers: Int) = meter.measure(one, SaveTarget.USB,
            TransferSample(longArrayOf(0, have), 300_000, 0, peers, false), at)
        assertEquals(TransferPhase.CONNECTING, read(0, 0, 0).total.phase)
        assertEquals(300_000L, read(1000, 350, 1).total.rate)
        val lost = read(2000, 350, 0)
        assertEquals(TransferPhase.NO_SOURCES, lost.files.getValue(1).phase)
        assertEquals(35, lost.files.getValue(1).percent)
        assertEquals(0L, lost.files.getValue(1).rate)
        assertEquals(0L, lost.total.rate)
        assertEquals(TransferPhase.DOWNLOADING, read(3000, 360, 1).total.phase)
        assertEquals(TransferPhase.SAVED, read(4000, 1000, 0).total.phase)
    }

    @Test fun checkQueueAndErrorDoNotClaimThatPreallocationIsACompleteDownload() {
        val checking = sample(1000, 2000, phase = TransferPhase.CHECKING)
        assertEquals(43, checking.files.getValue(4).percent)
        assertEquals(TransferPhase.CHECKING, checking.total.phase)
        assertEquals(TransferPhase.FAILED, sample(0, 0, phase = TransferPhase.FAILED).total.phase)
        assertEquals(TransferPhase.QUEUED, sample(300, 10, phase = TransferPhase.QUEUED).total.phase)
        val partial = sample(999, 2000)
        assertEquals(99, partial.total.percent)
        assertEquals(TransferPhase.DOWNLOADING, partial.total.phase)
        assertEquals(TransferPhase.SAVED, sample(1000, 2000).total.phase)
    }

    @Test fun splitFatFilesAndRollingWindowsCountOnlyTheirOwnParts() {
        val split = a.copy(partBytes = 400, firstPart = 2)
        val window = b.copy(storeBytes = 500, firstPart = 5)
        val selected = pack.copy(files = listOf(split, window))
        val snap = meter.measure(selected, SaveTarget.TV, TransferSample(
            longArrayOf(9000, 200, 400, 0, 200, 500, 3000), 90, 20, 1, false,
        ), 1000)
        assertEquals(60, snap.files.getValue(1).percent)
        assertEquals(73, snap.total.percent)
        assertEquals(TransferPhase.BUFFERED, snap.files.getValue(4).phase)
        assertEquals(TransferPhase.DOWNLOADING, snap.total.phase)
    }

    @Test fun onlyReportSavedAfterTheLastVerifiedBytesHaveBeenWritten() {
        val data = TransferSample(longArrayOf(0, 1000, 0, 0, 2000), 0, 0, 0, true, pendingWrites = setOf(4))
        val writing = meter.measure(pack, SaveTarget.USB, data, 1)
        assertEquals(TransferPhase.SAVED, writing.files.getValue(1).phase)
        assertEquals(TransferPhase.SAVING, writing.files.getValue(4).phase)
        assertEquals(TransferPhase.SAVING, writing.total.phase)
        assertEquals(99, writing.total.percent)
        val failed = meter.measure(pack, SaveTarget.USB, data.copy(overridePhase = TransferPhase.FAILED), 2)
        assertEquals(TransferPhase.FAILED, failed.total.phase)
        val done = meter.measure(pack, SaveTarget.USB, data.copy(pendingWrites = emptySet()), 3)
        assertEquals(TransferPhase.SAVED, done.total.phase)
        assertEquals(100, done.total.percent)
    }
}
