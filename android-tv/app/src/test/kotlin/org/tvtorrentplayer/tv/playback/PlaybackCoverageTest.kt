package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PlaybackCoverageTest {
    private val movie = listOf(PlaybackChain.Slice(0, "movie", 1000L, 0L, 0L))

    @Test fun pausedQueueStaysAtFourteenSecondsWhileUsbBufferGrows() {

        val slices = listOf(PlaybackChain.Slice(0, "film", 16_535_151_540L, 0, 0))
        val clock = PlaybackTransport.FilmClock(9_390, 6_070_112)
        val piece = 4 * 1024 * 1024
        fun snapshot(count: Int) = PlaybackCoverage.measure(slices, piece, 49_283_072) {
            it < count || it == 3942
        }!!
        val early = snapshot(24)
        val later = snapshot(100)
        assertEquals(24L * piece - 49_283_072, early.contiguous)
        assertEquals(100L * piece - 49_283_072, later.contiguous)
        assertTrue(later.permille > early.permille)
        assertTrue(later.aheadMs(clock, 14_000)!! > 120_000)
        assertTrue(later.aheadMs(clock, 14_000)!! > early.aheadMs(clock, 14_000)!!)
    }

    @Test fun isolatedPiecesChangePercentageButNotReserve() {
        val first = PlaybackCoverage.measure(movie, 100, 150) { it < 3 }!!
        val extra = PlaybackCoverage.measure(movie, 100, 150) { it < 3 || it >= 5 }!!
        assertEquals(300, first.permille)
        assertEquals(800, extra.permille)
        assertEquals(150L, extra.contiguous)
        assertEquals(first.contiguous, extra.contiguous)
        assertFalse(extra.toEnd)
    }

    @Test fun cursorInsideMissingPieceDoesNotJumpToLaterData() {
        val sample = PlaybackCoverage.measure(movie, 100, 399) { it != 3 }!!
        assertEquals(0L, sample.contiguous)
        assertEquals(14_000L, sample.aheadMs(PlaybackTransport.FilmClock(10_000, 100_000), 14_000))
    }

    @Test fun queueIsCountedOnceAndEstimateStopsAtFilmEnd() {
        val clock = PlaybackTransport.FilmClock(10_000, 100_000)
        val sample = PlaybackCoverage.measure(movie, 100, 200) { it < 6 }!!

        assertEquals(50_000L, sample.aheadMs(clock, 10_000))
        assertEquals(90_000L, sample.aheadMs(clock, 200_000))
        assertEquals(0L, sample.aheadMs(clock.copy(positionMs = 100_000), 10_000))
    }

    @Test fun seekPastHoleCanReachEndWithoutClaimingFullDownload() {
        val forward = PlaybackCoverage.measure(movie, 100, 400) { it >= 4 }!!
        assertTrue(forward.toEnd)
        assertFalse(forward.complete)
        assertEquals(600, forward.permille)
        assertEquals(60_000L, forward.aheadMs(PlaybackTransport.FilmClock(40_000, 100_000), 14_000))
        val back = PlaybackCoverage.measure(movie, 100, 200) { it >= 4 }!!
        assertFalse(back.toEnd)
        assertEquals(0L, back.contiguous)
    }

    @Test fun partialFirstAndLastPiecesOfOneEpisodeExcludeItsNeighbours() {
        val episode = listOf(PlaybackChain.Slice(3, "episode", 214L, 0, 375))
        val sample = PlaybackCoverage.measure(episode, 100, 15) { it != 4 }!!
        assertFalse(sample.complete)
        val local = PlaybackCoverage.measure(episode, 100, 15) { it in 3..5 }!!
        assertTrue(local.complete)
        assertEquals(114L, sample.verified)
        assertEquals(10L, sample.contiguous)
        assertEquals(532, sample.permille)
    }

    @Test fun dvdChainUsesLogicalOrderAndOnlyTheBytesOfEachFile() {
        val chain = listOf(
            PlaybackChain.Slice(1, "a", 110, 0, 17),
            PlaybackChain.Slice(2, "b", 63, 110, 127),
            PlaybackChain.Slice(4, "c", 111, 173, 590),
        )
        val sample = PlaybackCoverage.measure(chain, 100, 109) { it in setOf(1, 5, 7) }!!
        assertEquals(90L + 10 + 1, sample.verified)
        assertEquals(64L + 10, sample.contiguous)
    }

    @Test fun aSingleMissingByteNeverRoundsUpToComplete() {
        val slices = listOf(PlaybackChain.Slice(1, "a", 10_001L, 0, 0))
        val partial = PlaybackCoverage.measure(slices, 1000, 2100) { it < 10 }!!
        assertEquals(999, partial.permille)
        assertFalse(partial.toEnd)
        val complete = PlaybackCoverage.measure(slices, 1000, 2100) { true }!!
        assertEquals(1000, complete.permille)
        assertTrue(complete.toEnd)
    }

    @Test fun unavailableTimingOrMissingReaderDoesNotInventAReserve() {
        assertNull(PlaybackCoverage.measure(emptyList(), 50, 0) { true })
        assertNull(PlaybackCoverage.measure(movie, 0, 0) { true })
        val sample = PlaybackCoverage.measure(movie, 100, 0) { it < 2 }!!
        assertNull(sample.aheadMs(PlaybackTransport.FilmClock(0, -1L), 15_000))
        assertNull(sample.aheadMs(PlaybackTransport.FilmClock(50_000, 100_000), 0))
        assertEquals(20_000L, sample.aheadMs(PlaybackTransport.FilmClock(0, 100_000), 14_000))
    }

    @Test fun fragmentedSlicesMatchByteByByteReference() {
        val random = Random(153)
        repeat(1000) {
            val length = random.nextInt(1, 51)
            val have = BooleanArray(1000) { random.nextBoolean() }
            val expected = mutableListOf<Boolean>()
            var absolute = random.nextInt(75)
            val slices = List(random.nextInt(1, 7)) { index ->
                val size = random.nextInt(1, 99)
                val slice = PlaybackChain.Slice(index, "", size.toLong(), expected.size.toLong(), absolute.toLong())
                repeat(size) { expected += have[absolute++ / length] }
                absolute += random.nextInt(26)
                slice
            }
            val cursor = random.nextInt(expected.size + 1)
            val sample = PlaybackCoverage.measure(slices, length, cursor.toLong()) { have[it] }!!
            assertEquals(expected.count { it }.toLong(), sample.verified)
            assertEquals(expected.drop(cursor).takeWhile { it }.size.toLong(), sample.contiguous)
        }
    }
}
