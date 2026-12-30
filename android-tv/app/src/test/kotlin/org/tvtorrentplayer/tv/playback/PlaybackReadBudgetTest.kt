package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackReadBudgetTest {
    private val mib = 1_048_576
    private fun rate(availableMiB: Int, sinceMs: Long = Long.MAX_VALUE, reading: Boolean = true) =
        PlaybackReadBudget.downloadLimit(16_535_151_540L, 6_070_112L, availableMiB.toLong() * mib, sinceMs, reading)

    @Test
    fun fastSwarmBacksOffWhenVerifiedBytesAreSlowToRead() {
        assertEquals(mib / 2, rate(280, 300))
        assertEquals(mib / 2, rate(280, 5999))
        assertTrue(rate(280, 6000) > 2_725_000)
        assertTrue(rate(280, 6000) < 4 * mib)
        assertTrue(rate(26, 8_000) < rate(26, 46_000))
    }

    @Test
    fun freshSeekOrThinReserveStillRefillsAfterSlowRead() {
        assertTrue(rate(0, 1) >= 5 * mib)
        assertTrue(rate(6, 300) > rate(26, 300))
        assertTrue(rate(50) >= rate(100))
        assertEquals(0, rate(280, 200, reading = false))
        assertEquals(0, PlaybackReadBudget.downloadLimit(100, 0, 5000, 5, true))
    }

    @Test
    fun protectHeaderReadsBeforeTheDecoderKnowsTheDuration() {
        assertEquals(0, PlaybackReadBudget.downloadLimit(500L * mib, -1, 8L * mib, 100L, true))
        assertEquals(mib / 2, PlaybackReadBudget.downloadLimit(500L * mib, -1, 48L * mib, 100L, true))
        assertEquals(4 * mib, PlaybackReadBudget.downloadLimit(500L * mib, -1, 48L * mib, Long.MAX_VALUE, true))
    }

    @Test
    fun highBitrateDoesNotGetACapBelowItsNeeds() {
        assertTrue(PlaybackReadBudget.downloadLimit(54_000_000_000L, 5_400_000, 90_000_000, 8000, true) > 10_000_000)
    }

    @Test
    fun playerAndHistoryScaleDownOnSmallDevices() {
        assertEquals(56 * mib, PlaybackReadBudget.playerBytes(192L * mib))
        assertEquals(24 * mib, PlaybackReadBudget.playerBytes(96L * mib))
        assertEquals(0L, PlaybackReadBudget.historyExtra(32L * mib))
        assertEquals(16L * mib, PlaybackReadBudget.historyExtra(80L * mib))
        assertEquals(32L * mib, PlaybackReadBudget.historyExtra(1024L * mib))
    }
}
