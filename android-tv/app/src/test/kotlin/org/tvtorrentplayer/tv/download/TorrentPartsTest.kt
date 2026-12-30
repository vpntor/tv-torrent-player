package org.tvtorrentplayer.tv.download

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class TorrentPartsTest {
    @Test
    fun oldCatalogAndOrdinaryVolumesStillUseTheLogicalFileIndex() {
        val item = LibraryFile(2, "movie.mkv", 123)
        assertEquals(123L, item.verifiedBytes(longArrayOf(7, 2, 123)))
        assertEquals(listOf(File("movie.mkv")), TorrentParts.paths(File("."), item).map { it.normalize() })
    }

    @Test
    fun splitFileCanExceedFourGiBAndFollowingEpisodesKeepTheirOwnProgress() {
        val large = (4L shl 30) + 1L
        val sizes = longArrayOf(3, large, 88)
        val chunk = TorrentParts.PART_BYTES
        assertArrayEquals(intArrayOf(0, 1, 34, 35), TorrentParts.starts(sizes, chunk))
        assertEquals(32, TorrentParts.count(4L shl 30, chunk))
        val file = LibraryFile(1, "movie.mkv", large, partBytes = chunk, firstPart = 1)
        val progress = LongArray(35) { chunk }
        progress[33] = 1
        progress[34] = 88
        assertEquals(large, file.verifiedBytes(progress))
        progress[10] = 0
        assertEquals(large - chunk, file.verifiedBytes(progress))
        assertEquals(88L, LibraryFile(2, "other.mkv", 88, partBytes = chunk, firstPart = 34).verifiedBytes(progress))
        assertEquals("parts/1/32.bin", TorrentParts.paths(File("root"), file).last().relativeTo(File("root")).path)
    }

    @Test
    fun aFatIndexSeekAllocatesASmallPartAndV2FilesRemainIntact() {
        val mib = 1L shl 20
        assertEquals(0L, TorrentParts.fatLayout(12 * mib, 12 * mib, false))
        assertEquals(16 * mib, TorrentParts.fatLayout(140 * mib, 140 * mib, false))
        assertEquals(16 * mib, TorrentParts.fatLayout(14L shl 30, 14L shl 30, false))
        assertEquals(128 * mib, TorrentParts.fatLayout(14L shl 30, 140L shl 30, false))
        assertEquals(0L, TorrentParts.fatLayout(140 * mib, 140 * mib, true))
        assertNull(TorrentParts.fatLayout(4L shl 30, 4L shl 30, true))
    }
}
