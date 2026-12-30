package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackKeepPlayingTest {
    @Test
    fun aLocalTailOrEndOfMovieMustNotTriggerFindAnotherRelease() {
        assertFalse(PlaybackProgress.waitingForPeers(0, true, false, false, false))
        assertFalse(PlaybackProgress.waitingForPeers(0, false, true, false, false))
        assertFalse(PlaybackProgress.waitingForPeers(0, false, false, false, true))
        assertFalse(PlaybackProgress.waitingForPeers(0, false, false, true, false))
        assertTrue(PlaybackProgress.waitingForPeers(0, false, false, false, false))
    }

    @Test
    fun playheadPiecesOutrankTheRestOfTheWindow() {
        val atPlayhead = PlaybackPieceOrder.rankAhead(0)
        val next = PlaybackPieceOrder.rankAhead(1)
        val later = PlaybackPieceOrder.RANK_REST_OF_WINDOW
        assertTrue(atPlayhead > later)
        assertTrue(next > later)
        assertTrue(atPlayhead > PlaybackPieceOrder.RANK_FILE_EDGE)
    }

    @Test
    fun containerIndexIsFetchedAfterThePlayhead() {
        val playhead = PlaybackPieceOrder.deadlineMs(0, atFileEdge = false)
        val lastUrgent = PlaybackPieceOrder.deadlineMs(8, atFileEdge = false)
        val index = PlaybackPieceOrder.deadlineMs(-40, atFileEdge = true)
        val filler = PlaybackPieceOrder.deadlineMs(30, atFileEdge = false)
        assertEquals(0, playhead)
        assertEquals(800, lastUrgent)
        assertEquals(PlaybackPieceOrder.EDGE_DEADLINE_MS, index)
        assertTrue(index!! > lastUrgent!!)
        assertNull(filler)
    }

    @Test
    fun resumeRequestsBothEndsBeforeSpeculativePicturePieces() {
        fun due(piece: Int) = PlaybackPieceOrder.openingDeadlineMs(piece, 0, 232, 227)
        assertEquals(0, due(0))
        assertEquals(0, due(227))
        assertTrue(due(232)!! < PlaybackPieceOrder.deadlineMs(1, false)!!)
        assertNull(due(228))
        assertEquals(0, PlaybackPieceOrder.openingDeadlineMs(5, 5, 5, 5))
    }

    @Test
    fun largePiecesKeepTheOpeningSmallAndSmallPiecesKeepTheirLookahead() {
        assertEquals(2, PlaybackSeekPriority.urgentLead(16 shl 20))
        assertEquals(1, PlaybackSeekPriority.urgentLead(64 shl 20))
        assertEquals(8, PlaybackSeekPriority.urgentLead(4 shl 20))
        assertEquals(8, PlaybackSeekPriority.urgentLead(512 shl 10))
    }

    @Test
    fun stuckPlayheadWithPeersIsNotPlayingThrough() {
        val playing = PlaybackProgress.isPlayingThrough(
            positionAdvanced = false,
            readyAndPlaying = true,
            bufferAheadMs = 4_000L,
            peers = 7,
        )
        assertFalse(playing)
    }
}
