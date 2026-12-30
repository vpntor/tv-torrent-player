package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowRecheckTest {
    @Test
    fun rangesShareOneCheckAndNewHolesSurvive() {
        val recheck = WindowRecheck()
        recheck.holes.addAll(listOf(123, 125))
        assertFalse(recheck.begin(121))
        assertTrue(recheck.begin(125))
        assertFalse(recheck.begin(123))
        assertFalse(recheck.takeReplan())
        recheck.observed(checking = false) { true }
        assertTrue(125 in recheck.holes)
        assertFalse(recheck.begin(125))
        recheck.observed(checking = true) { false }
        recheck.holes.add(210)
        recheck.observed(checking = false) { true }
        assertEquals(setOf(210), recheck.holes)
        assertTrue(recheck.takeReplan())
        assertFalse(recheck.takeReplan())
        assertFalse(recheck.begin(123))
        recheck.holes.add(123)
        assertTrue(recheck.begin(123))
    }

    @Test
    fun readerAheadOfWindowAnchorReceivesDeadlinesUntilSuperseded() {
        val anchor = 160L shl 20
        val read = anchor + (45L shl 20)
        assertTrue(PlaybackSeekPriority.urgentRead(read, anchor, read, -1, false))
        assertFalse(PlaybackSeekPriority.urgentRead(read, anchor, read, -1, true))
        assertFalse(PlaybackSeekPriority.urgentRead(read, anchor, read, 0, false))
        assertFalse(PlaybackSeekPriority.urgentRead(read, anchor, anchor, -1, false))
    }

    @Test
    fun aFastCheckMayFinishBetweenStatusUpdates() {
        val recheck = WindowRecheck()
        recheck.holes.addAll(listOf(3, 4))
        assertTrue(recheck.begin(3))
        recheck.observed(checking = false) { it != 3 }
        assertTrue(recheck.holes.isEmpty())
        assertFalse(recheck.begin(4))
    }

    @Test
    fun backwardSeekEvictsStaleFutureAndRetainsContainerEdgesWithinBudget() {
        val m = 1024L * 1024
        val len = m.toInt()
        val slices = listOf(PlaybackChain.Slice(0, "a.mkv", 900 * m, 0L, 157))
        val wanted = PlaybackChain.wantedPieces(130 * m, slices, len, PlaybackWindow.fitAhead(524 * m, len))
        assertTrue(wanted.size <= 556)
        assertTrue(0 in wanted && 900 in wanted && 130 in wanted && 620 in wanted)
        val drop = PlaybackChain.outsideWindow(slices, len, wanted)
        assertTrue(700 in drop && 30 in drop)
        assertTrue(wanted.none { it in drop })
        assertEquals(901, wanted.size + drop.size)
        assertTrue(PlaybackChain.outsideWindow(slices, len, intArrayOf()).isEmpty())
    }
}
