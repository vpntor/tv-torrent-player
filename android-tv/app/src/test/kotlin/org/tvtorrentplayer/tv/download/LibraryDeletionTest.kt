package org.tvtorrentplayer.tv.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LibraryDeletionTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun library(): LibraryEntry {
        val home = tmp.newFolder("library", "abcd")
        val files = File(home, "files").apply { mkdirs() }
        val source = File(home, "source.torrent").apply { writeText("torrent") }
        val one = LibraryFile(1, "one.mkv", 4)
        val split = LibraryFile(5, "five.mkv", 11, partBytes = 4)
        val entry = LibraryEntry("abcd", "m", "title", "url", files.path, source.path, listOf(one, split))
        for (file in entry.files) {
            for (path in TorrentParts.paths(files, file)) {
                path.parentFile?.mkdirs()
                path.writeText("data")
            }
        }
        return entry
    }

    @Test fun selectingOneEpisodeRemovesEveryPartButKeepsOtherEpisodesAndTheSource() {
        val entry = library()
        val files = File(entry.savePath)
        val one = File(files, "one.mkv")
        val sibling = File(files.parentFile!!.parentFile!!, "unrelated").apply { writeText("untouched") }
        val parts = TorrentParts.paths(files, entry.files[1])
        assertTrue(parts.last().delete())
        assertTrue(LibraryDeletion.remove(entry, setOf(5)))
        assertTrue(parts.none { it.exists() })
        assertTrue(one.isFile)
        assertTrue(File(entry.torrentPath).isFile)
        val last = entry.copy(files = listOf(entry.files.first()))
        File(files, ".spill.parts").writeText("spill")
        assertTrue(LibraryDeletion.remove(last, setOf(1)))
        assertFalse(files.parentFile!!.exists())
        assertTrue(sibling.isFile)
    }

    @Test fun unremovableFileIsAnErrorAndCanBeRetried() {
        val entry = library()
        val blocked = File(entry.savePath, "one.mkv")
        assertTrue(blocked.delete())
        assertTrue(blocked.mkdir())
        val child = File(blocked, "busy").apply { writeText("busy") }
        assertFalse(LibraryDeletion.remove(entry, setOf(1)))
        assertTrue(child.delete())
        assertTrue(LibraryDeletion.remove(entry, setOf(1)))
        assertTrue(File(entry.torrentPath).isFile)
    }

    @Test fun aLinkInTheDownloadCannotEraseAnUnrelatedDirectory() {
        val entry = library()
        val outside = tmp.newFolder("kept")
        val keep = File(outside, "movie.mkv").apply { writeText("preserve this") }
        val link = File(entry.savePath, "link")
        java.nio.file.Files.createSymbolicLink(link.toPath(), outside.toPath())
        val redirected = entry.copy(files = listOf(entry.files.first().copy(relativePath = "link/movie.mkv"), entry.files.last()))
        assertFalse(LibraryDeletion.remove(redirected, setOf(1)))
        assertTrue(LibraryDeletion.remove(entry, setOf(1, 5)))
        assertTrue(keep.isFile)
    }

    @Test fun unknownIndexForeignDirectoryAndEscapingPathsAreNeverDeleted() {
        val entry = library()
        val source = File(entry.torrentPath)
        assertFalse(LibraryDeletion.remove(entry, setOf(6)))
        assertFalse(LibraryDeletion.remove(entry.copy(infoHash = "another"), setOf(1, 5)))
        val bad = entry.copy(files = listOf(entry.files.first().copy(relativePath = "../source.torrent"), entry.files.last()))
        assertFalse(LibraryDeletion.remove(bad, setOf(1)))
        assertTrue(source.isFile)
    }
}
