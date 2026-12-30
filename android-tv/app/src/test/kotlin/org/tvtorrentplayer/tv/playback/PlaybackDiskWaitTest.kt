package org.tvtorrentplayer.tv.playback

import org.junit.Assert.*
import org.junit.Test

class PlaybackDiskWaitTest {
    private val mb = 1024L * 1024
    @Test
    fun slowSourceAccumulatesDeficitInsteadOfResumingEveryFewSeconds() {
        val size = 146 * mb
        val rate = 800 * 1024L
        val initial = PlaybackWait.diskWaitSeconds(size, 90_000, 0, 16 * mb, rate, size)
        assertTrue(initial in 80..110)
        assertEquals(0L, PlaybackWait.diskWaitSeconds(size, 90_000, 0, 94 * mb, rate, size))
        assertEquals(0L, PlaybackWait.diskWaitSeconds(size, 90_000, 120 * mb, 26 * mb, rate, size))
    }

    @Test
    fun fastSourceAndSmallMovingWindowDoNotWaitForAnImpossibleAmount() {
        assertEquals(0L, PlaybackWait.diskWaitSeconds(146 * mb, 90_000, 0, 0, 3 * mb, 64 * mb))
        assertEquals(0L, PlaybackWait.diskWaitSeconds(146 * mb, 90_000, 0, 48 * mb, 450_000, 64 * mb))
        assertEquals(0L, PlaybackWait.diskWaitSeconds(146 * mb, -1, 0, 0, 450_000, 64 * mb))
    }
}
