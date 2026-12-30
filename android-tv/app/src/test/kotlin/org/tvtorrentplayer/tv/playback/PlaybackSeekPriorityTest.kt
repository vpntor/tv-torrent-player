package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSeekPriorityTest {

    @Test
    fun explicitSeekMovesEvenASmallJumpAndAPassiveDriftDoesNot() {
        val origin = 100L * 1024 * 1024
        val nearby = origin + 2L * 1024 * 1024
        assertTrue(PlaybackSeekPriority.shouldRetarget(origin, nearby, explicitSeek = true))
        assertFalse(PlaybackSeekPriority.shouldRetarget(origin, nearby, explicitSeek = false))
        assertTrue(
            PlaybackSeekPriority.shouldRetarget(
                origin,
                origin + PlaybackSeekPriority.PASSIVE_MOVE_BYTES,
                explicitSeek = false,
            ),
        )
        assertFalse(PlaybackSeekPriority.shouldRetarget(origin, origin, explicitSeek = true))
    }

    @Test
    fun explicitSeekKeepsItsByteWhileTheRestartGateIsOn() {
        val far = 700L * 1024 * 1024
        val gate = PlaybackWindowAnchor.RESTART_READ_GATE_BYTES
        assertEquals(far, PlaybackSeekPriority.requestedByte(far, gate, explicitSeek = true))
        assertEquals(0L, PlaybackSeekPriority.requestedByte(far, gate, explicitSeek = false))
    }

    @Test
    fun farSeekWantsTheNewPiecesAndDropsTheOpening() {
        val piece = 1024 * 1024
        val file = 2_000L * piece
        val ahead = 64L * piece
        val behind = 8L * piece
        val edge = 2L * piece
        val opening = PlaybackWindow.wantedPieces(0L, 0L, file, piece, ahead, behind, edge).toSet()
        val farByte = 1_200L * piece
        val far = PlaybackWindow.wantedPieces(farByte, 0L, file, piece, ahead, behind, edge).toSet()
        val drop = PlaybackWindow.piecesToDrop(farByte, 0L, file, piece, behind, edge).toSet()
        val center = 1_200
        assertTrue(center in far)
        assertTrue(center + 1 in far)
        assertTrue(center + 4 in far)
        assertFalse(center in opening)
        assertFalse(400 in far)
        assertTrue(400 in drop)
        assertFalse(center in drop)
        val urgent = PlaybackSeekPriority.urgentPieces(center, pieceCount = 2_000).toSet()
        assertEquals((center..center + PlaybackSeekPriority.URGENT_LEAD).toSet(), urgent)
        assertFalse(400 in urgent)
    }

    @Test
    fun pictureReadFollowsAFarOffsetAndIgnoresTheHeader() {
        val resume = 500L * 1024 * 1024
        assertFalse(PlaybackSeekPriority.shouldFollowPictureRead(resume, 0L))
        assertFalse(PlaybackSeekPriority.shouldFollowPictureRead(resume, resume + 100_000L))
        assertTrue(PlaybackSeekPriority.shouldFollowPictureRead(0L, resume))
    }

    @Test
    fun abandonedReadDoesNotDeadlineAPieceTheWindowLeft() {
        val window = 800L * 1024 * 1024
        val skipped = 200L * 1024 * 1024
        assertFalse(PlaybackSeekPriority.mayDeadlinePiece(skipped, window, followsPicture = true))
        assertTrue(PlaybackSeekPriority.mayDeadlinePiece(window + 1024, window, followsPicture = true))
        assertFalse(PlaybackSeekPriority.mayDeadlinePiece(skipped, 0L, followsPicture = true))
    }

    @Test
    fun oldReadCursorDoesNotUndoASeek() {
        val seek = 668L * 1024 * 1024
        val oldEnd = 923L * 1024 * 1024
        assertFalse(PlaybackSeekPriority.readMatchesSeek(oldEnd, seek))
        assertTrue(PlaybackSeekPriority.readMatchesSeek(seek + 8L * 1024 * 1024, seek))
        val held = PlaybackSeekPriority.windowWhileSeeking(
            playbackByte = seek,
            mediaReadByte = oldEnd,
            aheadBytes = 792L * 1024 * 1024,
            keepBehindBytes = 32L * 1024 * 1024,
            seekLockByte = seek,
        )
        assertEquals(seek, held)
        val followed = PlaybackSeekPriority.windowWhileSeeking(
            playbackByte = seek,
            mediaReadByte = seek + 40L * 1024 * 1024,
            aheadBytes = 792L * 1024 * 1024,
            keepBehindBytes = 32L * 1024 * 1024,
            seekLockByte = -1L,
        )
        assertTrue(followed >= seek)
    }

    @Test
    fun farSeekReadWaitsLongEnoughForPeers() {
        assertTrue(PlaybackTuning.STREAM_READ_TIMEOUT_MS >= 90_000L)
    }

    @Test
    fun onlyAFreshPictureMayCorrectAWrongVbrEstimate() {
        val big = 1_000_000_000L
        val estimate = big * 3
        val actual = estimate - 200_000_000L
        assertFalse(PlaybackSeekPriority.readMatchesSeek(actual, estimate))
        assertTrue(PlaybackSeekPriority.acceptRange(big, actual, estimate, false))
        assertFalse(PlaybackSeekPriority.acceptRange(big, actual, estimate, true))
        assertFalse(PlaybackSeekPriority.acceptRange(big, 0L, estimate, false))
        assertTrue(PlaybackSeekPriority.acceptRange(big, 0L, 0L, false))
        assertTrue(PlaybackSeekPriority.acceptRange(big, big, estimate, false))
        assertFalse(PlaybackSeekPriority.acceptRange(big, 0L, -1L, false))
    }
}
