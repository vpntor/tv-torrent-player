package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackChainTest {
    @Test
    fun dvdTitleChainsLaterVobsAndSkipsTheMenu() {
        val menu = file(0, "Matrix/VIDEO_TS/VTS_02_0.VOB", 20_000)
        val first = file(1, "Matrix/VIDEO_TS/VTS_02_1.VOB", 1_000)
        val second = file(3, "Matrix/VIDEO_TS/VTS_02_2.VOB", 800)
        val otherTitle = file(4, "Matrix/VIDEO_TS/VTS_01_1.VOB", 5_000)
        val chain = DvdTitleChain.expand(first, listOf(second, otherTitle, menu, first))
        assertEquals(listOf(1, 3), chain.map { it.index })
    }

    @Test
    fun aSingleVideoFileStaysOneFile() {
        val movie = file(2, "Films/matrix.mkv", 50_000)
        val chain = DvdTitleChain.expand(movie, listOf(movie, file(3, "Films/matrix.srt", 100)))
        assertEquals(listOf(movie), chain)
    }

    @Test
    fun theMenuVobIsNotExpanded() {
        val menu = file(0, "VIDEO_TS/VTS_02_0.VOB", 20_000)
        val feature = file(1, "VIDEO_TS/VTS_02_1.VOB", 1_000)
        val chain = DvdTitleChain.expand(menu, listOf(menu, feature))
        assertEquals(listOf(menu), chain)
    }

    @Test
    fun oneFileRequestsTheSamePiecesAsTheOldWindow() {
        val slice = PlaybackChain.build(listOf(file(0, "a.mkv", 50_000))) { 0L }.single()
        val got = PlaybackChain.wantedPieces(
            logicalPlay = 10_000,
            slices = listOf(slice),
            pieceLength = 1_000,
            aheadBytes = 20_000,
            keepBehindBytes = 5_000,
            edgeBytes = 2_000,
        ).toSet()
        val old = PlaybackWindow.wantedPieces(
            playByteInFile = 10_000,
            fileOffsetInTorrent = 0,
            fileSize = 50_000,
            pieceLength = 1_000,
            aheadBytes = 20_000,
            keepBehindBytes = 5_000,
            edgeBytes = 2_000,
        ).toSet()
        assertEquals(old, got)
        val dropped = PlaybackChain.piecesToDrop(
            logicalPlay = 30_000,
            slices = listOf(slice),
            pieceLength = 1_000,
            keepBehindBytes = 5_000,
            edgeBytes = 2_000,
        ).toSet()
        val oldDropped = PlaybackWindow.piecesToDrop(
            playByteInFile = 30_000,
            fileOffsetInTorrent = 0,
            fileSize = 50_000,
            pieceLength = 1_000,
            keepBehindBytes = 5_000,
            edgeBytes = 2_000,
        ).toSet()
        assertEquals(oldDropped, dropped)
    }

    @Test
    fun playNearTheEndOfTheFirstVobRequestsTheNextFile() {
        val piece = 2_097_152
        val vob = 1_073_741_824L
        val slices = PlaybackChain.build(
            listOf(
                file(2, "VIDEO_TS/VTS_02_1.VOB", vob),
                file(3, "VIDEO_TS/VTS_02_2.VOB", vob),
            ),
        ) { index -> if (index == 2) 0L else vob }
        val play = 1_040_185_344L
        val ahead = 1_023_205_376L
        val wanted = PlaybackChain.wantedPieces(
            logicalPlay = play,
            slices = slices,
            pieceLength = piece,
            aheadBytes = ahead,
            keepBehindBytes = 32L * 1024 * 1024,
            edgeBytes = 8L * 1024 * 1024,
        )
        val nextFilePiece = (vob / piece).toInt()
        assertTrue(wanted.any { it >= nextFilePiece })
        val lead = PlaybackChain.nextFileLeadPieces(play, slices, piece, ahead)
        assertEquals(4, lead.size)
        assertTrue(lead.all { it >= nextFilePiece })
        val onlyFirstFile = PlaybackWindow.wantedPieces(
            playByteInFile = play,
            fileOffsetInTorrent = 0,
            fileSize = vob,
            pieceLength = piece,
            aheadBytes = ahead,
            keepBehindBytes = 32L * 1024 * 1024,
            edgeBytes = 8L * 1024 * 1024,
        )
        assertFalse(onlyFirstFile.any { it >= nextFilePiece })
    }

    @Test
    fun theNextVobTailIsRequestedWhenTheAheadWindowStopsShort() {
        val piece = 2_097_152
        val vob = 1_073_739_776L
        val slices = PlaybackChain.build(
            listOf(
                file(1, "VIDEO_TS/VTS_02_1.VOB", vob),
                file(2, "VIDEO_TS/VTS_02_2.VOB", vob),
                file(3, "VIDEO_TS/VTS_02_3.VOB", vob),
            ),
        ) { index -> (index - 1) * vob }
        val play = 1_040_185_344L
        val ahead = 995_207_168L
        val edge = 8L * 1024 * 1024
        val wanted = PlaybackChain.wantedPieces(play, slices, piece, ahead, 32L * 1024 * 1024, edge)
        val tails = PlaybackChain.nextFileTailPieces(play, slices, piece, ahead, edge)
        val nextTail = ((vob + vob - 1) / piece).toInt()
        assertTrue(tails.contains(nextTail))
        assertFalse(wanted.contains(nextTail))
    }

    @Test
    fun aSplitDvdDoesNotResumeAtTheSavedClockTime() {
        assertEquals(0L, PlaybackChain.resumePositionMs(6, 1_814_646L))
        assertEquals(1_814_646L, PlaybackChain.resumePositionMs(1, 1_814_646L))
    }

    @Test
    fun eachVobIsItsOwnStream() {
        assertEquals(listOf("/stream"), PlaybackChain.playbackPaths(1))
        val paths = PlaybackChain.playbackPaths(6)
        assertEquals(6, paths.size)
        assertEquals("/file/0", paths.first())
        assertEquals("/file/5", paths.last())
        val vob = 1_073_741_824L
        val slices = PlaybackChain.build(
            listOf(
                file(2, "VIDEO_TS/VTS_02_1.VOB", vob),
                file(3, "VIDEO_TS/VTS_02_2.VOB", vob),
            ),
        ) { index -> if (index == 2) 0L else vob }
        assertEquals(vob, slices.first().size)
        assertTrue(slices.first().size < PlaybackChain.logicalSize(slices))
    }

    @Test
    fun aSharedPieceStillInsideTheNextFileIsKept() {
        val slices = PlaybackChain.build(
            listOf(
                file(0, "VIDEO_TS/VTS_02_1.VOB", 1_500),
                file(1, "VIDEO_TS/VTS_02_2.VOB", 1_500),
            ),
        ) { index -> if (index == 0) 0L else 1_500L }
        val dropped = PlaybackChain.piecesToDrop(
            logicalPlay = 1_600,
            slices = slices,
            pieceLength = 1_000,
            keepBehindBytes = 100,
            edgeBytes = 0,
        )
        assertFalse(dropped.contains(1))
    }

    private fun file(index: Int, path: String, size: Long) = SelectedTorrentFile(index, path, size)
}
