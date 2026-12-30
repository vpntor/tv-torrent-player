package org.tvtorrentplayer.tv.download

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class LegacyDownloadsTest {
    private val hash = "1234567890abcdef1234567890abcdef12345678"
    private val magnet = "magnet:?xt=urn:btih:$hash"
    private val entry = LibraryEntry(hash, magnet, "Example", savePath = "files", torrentPath = "meta", files = emptyList())

    @Test
    fun classifyBothLocalRootsWithoutConfusingRemovableOrSimilarNames() {
        val privateFiles = File("/data/user/0/app/files")
        val old = File("/storage/emulated/0/Android/data/app/files")
        assertTrue(LegacyDownloads.onTv(privateFiles, privateFiles, old))
        assertTrue(LegacyDownloads.onTv(File(old, "library/x/files"), privateFiles, old))
        assertFalse(LegacyDownloads.onTv(File("/storage/ABCD-1234/Android/data/app/files"), privateFiles, old))
        assertFalse(LegacyDownloads.onTv(File(old.path + "-copy"), privateFiles, old))
        assertFalse(LegacyDownloads.onTv(File(old, "../cache"), privateFiles, old))
    }

    @Test
    fun linkOnlyUnambiguousHistoryAndKeepOriginalPaths() {
        val original = listOf(entry)
        val match = "release-a" to magnet
        val linked = LegacyDownloads.link(original, listOf(match, match))
        assertEquals(listOf(entry.copy(releaseUrl = "release-a")), linked)
        assertEquals(linked, LegacyDownloads.link(linked, listOf("new" to magnet)))
        assertEquals(original, LegacyDownloads.link(original, listOf(match, "release-b" to magnet)))
        assertEquals(original, LegacyDownloads.link(original, listOf("release-c" to null)))
        assertEquals(original, LegacyDownloads.link(original, listOf("release-d" to magnet.replace(hash, "a".repeat(40)))))
    }
}
