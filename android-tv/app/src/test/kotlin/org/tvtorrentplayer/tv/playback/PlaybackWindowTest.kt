package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackWindowTest {

    @Test
    fun keepsHeadTailAndThePlayWindow() {
        val wanted = PlaybackWindow.wantedPieces(
            playByteInFile = 5_000,
            fileOffsetInTorrent = 0,
            fileSize = 10_000,
            pieceLength = 1_000,
            aheadBytes = 2_000,
            keepBehindBytes = 1_000,
            edgeBytes = 500,
        ).toSet()
        assertTrue(0 in wanted)
        assertTrue(9 in wanted)
        assertTrue(5 in wanted)
        assertFalse(2 in wanted)
    }

    @Test
    fun dropsPiecesFullyBehindTheWindow() {
        val drop = PlaybackWindow.piecesToDrop(
            playByteInFile = 5_000,
            fileOffsetInTorrent = 0,
            fileSize = 10_000,
            pieceLength = 1_000,
            keepBehindBytes = 1_000,
            edgeBytes = 500,
        ).toSet()
        assertFalse(0 in drop)
        assertTrue(1 in drop)
        assertTrue(2 in drop)
        assertFalse(4 in drop)
        assertFalse(9 in drop)
    }
}
