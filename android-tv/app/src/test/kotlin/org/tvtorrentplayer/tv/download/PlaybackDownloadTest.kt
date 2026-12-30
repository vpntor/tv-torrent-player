package org.tvtorrentplayer.tv.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tvtorrentplayer.tv.playback.PlaybackTuning
import org.tvtorrentplayer.tv.playback.StorageGuard

class PlaybackDownloadTest {

    @Test
    fun oneGigabyteFreeStoresAPrefixOfAThirteenGigabyteFilm() {
        val free = 1L * 1024 * 1024 * 1024
        val file = 13L * 1024 * 1024 * 1024
        val reserve = StorageGuard.reserveBytes(free)
        assertEquals(512L * 1024 * 1024, reserve)
        val allowance = PlaybackDownload.allowance(free, reserve, file)
        assertTrue(allowance.accepted)
        assertTrue(allowance.partial)
        assertEquals(free - reserve, allowance.storeBytes)
    }

    @Test
    fun fileLargerThanFreeSpaceIsAcceptedWhenAUsefulPrefixFits() {
        val free = 200L * 1024 * 1024
        val reserve = 100L * 1024 * 1024
        val file = 12L * 1024 * 1024 * 1024
        val allowance = PlaybackDownload.allowance(free, reserve, file)
        assertTrue(allowance.accepted)
        assertTrue(allowance.partial)
        assertEquals(100L * 1024 * 1024, allowance.storeBytes)
        assertTrue(PlaybackDownload.aheadBytes(allowance.storeBytes) >= PlaybackTuning.STREAM_AHEAD_MIN_BYTES)
    }

    @Test
    fun noRoomAfterTheReserveIsRefused() {
        val free = 64L * 1024 * 1024
        val reserve = StorageGuard.reserveBytes(free)
        val file = 13L * 1024 * 1024 * 1024
        assertEquals(32L * 1024 * 1024, reserve)
        val allowance = PlaybackDownload.allowance(free, reserve, file)
        assertFalse(allowance.accepted)
        assertEquals(0L, allowance.storeBytes)
        assertFalse(allowance.partial)
    }

    @Test
    fun reserveThatUsesTheWholeDiskWritesNothing() {
        val allowance = PlaybackDownload.allowance(
            freeBytes = 100L,
            reserveBytes = 100L,
            fileSize = 13L * 1024 * 1024 * 1024,
        )
        assertFalse(allowance.accepted)
        assertEquals(0L, allowance.storeBytes)
    }

    @Test
    fun wholeFileIsStoredWhenItFitsUnderTheReserve() {
        val free = 8L * 1024 * 1024 * 1024
        val reserve = 2L * 1024 * 1024 * 1024
        val file = 700L * 1024 * 1024
        val allowance = PlaybackDownload.allowance(free, reserve, file)
        assertTrue(allowance.accepted)
        assertFalse(allowance.partial)
        assertEquals(file, allowance.storeBytes)
    }

    @Test
    fun aSecondFileWaitsUntilTheBudgetHasRoom() {
        val mb = 1024L * 1024
        val plan = PlaybackDownload.planFiles(
            filesInOrder = listOf(3 to 900 * mb, 4 to 800 * mb),
            budgetBytes = 512 * mb,
            resumeByte = 0L,
        )
        assertEquals(1, plan.size)
        assertEquals(3, plan[0].index)
        assertEquals(512 * mb, plan[0].storeBytes)
        assertEquals(0L, plan[0].resumeByte)
    }

    @Test
    fun resumePointIsWhereASingleFilmPrefixStarts() {
        val mb = 1024L * 1024
        val plan = PlaybackDownload.planFiles(
            filesInOrder = listOf(1 to 13L * 1024 * mb),
            budgetBytes = 512 * mb,
            resumeByte = 2L * 1024 * mb,
        )
        assertEquals(2L * 1024 * mb, plan.single().resumeByte)
        assertEquals(512 * mb, plan.single().storeBytes)
    }

    @Test
    fun prefixPiecesAreTheStartOfTheFile() {
        val piece = 1024 * 1024
        val file = 13L * 1024 * 1024 * 1024
        val store = 512L * 1024 * 1024
        val pieces = PlaybackDownload.prefixPieces(
            fileOffset = 0L,
            fileSize = file,
            pieceLength = piece,
            resumeByte = 0L,
            storeBytes = store,
        ).toSet()
        assertTrue(pieces.contains(0))
        assertTrue(pieces.contains(100))
        assertFalse(pieces.contains(2_000))
        assertTrue(pieces.contains((file / piece).toInt() - 1))
    }

    @Test
    fun resumePrefixSkipsTheAlreadyWatchedMiddle() {
        val piece = 1024 * 1024
        val pieces = PlaybackDownload.prefixPieces(
            fileOffset = 0L,
            fileSize = 200L * piece,
            pieceLength = piece,
            resumeByte = 100L * piece,
            storeBytes = 80L * piece,
        ).toSet()
        assertTrue(pieces.contains(0))
        assertFalse(pieces.contains(50))
        assertTrue(pieces.contains(80))
        assertTrue(pieces.contains(100))
    }

    @Test
    fun playStartKeepsThePrefetchedPrefix() {
        val mb = 1024L * 1024
        val slide = PlaybackDownload.slide(
            fileSize = 13L * 1024 * mb,
            budgetBytes = 500 * mb,
            downloadedFromByte = 0L,
            downloadedUntilByte = 500 * mb,
            playByte = 0L,
            keepBehindBytes = 32 * mb,
        )
        assertEquals(0L, slide.dropBytes)
        assertEquals(0L, slide.keepFromByte)
        assertEquals(500 * mb, slide.keepUntilByte)
        assertEquals(500 * mb, slide.admitUntilByte)
        assertTrue(slide.tailBytesWaiting > 0L)
    }

    @Test
    fun watchedPrefixFreesRoomForTheTail() {
        val mb = 1024L * 1024
        val slide = PlaybackDownload.slide(
            fileSize = 13L * 1024 * mb,
            budgetBytes = 500 * mb,
            downloadedFromByte = 0L,
            downloadedUntilByte = 500 * mb,
            playByte = 200 * mb,
            keepBehindBytes = PlaybackTuning.STREAM_KEEP_BEHIND_BYTES,
        )
        assertEquals(168 * mb, slide.dropBytes)
        assertEquals(168 * mb, slide.keepFromByte)
        assertEquals(500 * mb, slide.keepUntilByte)
        assertEquals(668 * mb, slide.admitUntilByte)
        assertEquals(13L * 1024 * mb - 668 * mb, slide.tailBytesWaiting)
    }

    @Test
    fun userDownloadStaysAndTheStreamCacheIsWiped() {
        assertFalse(PlaybackDownload.deleteDataOnExit(userDownload = true))
        assertTrue(PlaybackDownload.deleteDataOnExit(userDownload = false))
    }

    @Test
    fun wholeFileSaveStillAppliesThePiecePlan() {
        assertTrue(PlaybackDownload.piecePlanAfterAdd(savedFiles = 1))
        assertFalse(PlaybackDownload.piecePlanAfterAdd(savedFiles = 0))
        val piece = 1024 * 1024
        val pieces = PlaybackDownload.prefixPieces(
            fileOffset = 80L * piece,
            fileSize = 20L * piece,
            pieceLength = piece,
            resumeByte = 0L,
            storeBytes = 20L * piece,
        ).toSet()
        assertEquals((80..99).toSet(), pieces)
        assertFalse(pieces.contains(0))
        assertFalse(pieces.contains(100))
    }

    @Test
    fun anotherEpisodeDoesNotReuseTheDownloadDirectory() {
        assertFalse(PlaybackDownload.useSavedDownloadDirectory(fileIsListed = false))
        assertTrue(PlaybackDownload.useSavedDownloadDirectory(fileIsListed = true))
    }

    @Test
    fun uncataloguedPiecesAreNotTheSavedDownload() {
        val root = java.nio.file.Files.createTempDirectory("library-stray").toFile()
        try {
            val saved = java.io.File(root, "Show/S01/S1E06.mkv")
            val other = java.io.File(root, "Show/S06/S6E04.mkv")
            checkNotNull(saved.parentFile).mkdirs()
            checkNotNull(other.parentFile).mkdirs()
            saved.writeBytes(byteArrayOf(1))
            other.writeBytes(byteArrayOf(2))
            val stray = PlaybackDownload.uncataloguedFiles(root, setOf("Show/S01/S1E06.mkv"))
            assertEquals(listOf(other.absolutePath), stray.map { it.absolutePath })
        } finally {
            root.deleteRecursively()
        }
    }
}
