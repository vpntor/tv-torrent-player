package org.tvtorrentplayer.tv.download

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibraryResumeTest {
    @Test fun forgettingTheLastAllocationCleansOldFingerprintsForThatTorrentOnly() = kotlinx.coroutines.runBlocking {
        val hash = "a".repeat(40)
        val first = disk.newFile("$hash-first.fastresume")
        val second = disk.newFile("$hash-later.fastresume")
        val other = disk.newFile("${"b".repeat(40)}-other.fastresume")
        val unrelated = disk.newFile("$hash-data")
        val store = LibraryResume(disk.root, this) { null }
        store.forgetTorrent(hash)
        assertFalse(first.exists())
        assertFalse(second.exists())
        assertTrue(other.exists())
        assertTrue(unrelated.exists())
    }

    @get:Rule val disk = TemporaryFolder()

    private fun entry(vararg files: LibraryFile) =
        LibraryEntry("1234", "", "", "", disk.root.absolutePath, "", files.toList())

    @Test
    fun rejectMissingChangedAndRollingFiles() {
        val f = LibraryFile(1, "movie.mkv", 8L)
        assertNull(LibraryResume.fingerprint(entry(f)))
        val path = disk.newFile("movie.mkv").apply { writeBytes(ByteArray(8)) }
        val key = LibraryResume.fingerprint(entry(f))
        assertNotNull(key)
        assertEquals(key, LibraryResume.fingerprint(entry(f)))
        assertNull(LibraryResume.fingerprint(entry(f.copy(storeBytes = 6L))))
        assertTrue(path.setLastModified(path.lastModified() - 20000L))
        assertNotEquals(key, LibraryResume.fingerprint(entry(f)))
        path.appendBytes(byteArrayOf(0))
        assertNull(LibraryResume.fingerprint(entry(f)))
    }

    @Test
    fun allUsbPartsMustBePresentWithTheOriginalLayout() {
        val f = LibraryFile(0, "clip", 17L, partBytes = 8L)
        val pieces = TorrentParts.paths(disk.root, f)
        pieces.forEach {
            it.parentFile!!.mkdirs()
            it.writeBytes(ByteArray(8))
        }
        assertNull(LibraryResume.fingerprint(entry(f)))
        pieces.last().writeBytes(ByteArray(1))
        assertNotNull(LibraryResume.fingerprint(entry(f)))
        assertTrue(pieces[1].delete())
        assertNull(LibraryResume.fingerprint(entry(f)))
    }
}
