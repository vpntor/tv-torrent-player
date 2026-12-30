package org.tvtorrentplayer.tv.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException

class DownloadCatalogTest {
    private val hash = "a".repeat(40)
    private val other = "b".repeat(40)
    private val tv = LibraryEntry(
        hash, "magnet", "Same", "release", "/tv/library/$hash/files", "source",
        listOf(LibraryFile(1, "one.mkv", 3000, storeBytes = 250)),
    )
    private val usb = tv.copy(infoHash = hash.uppercase(), savePath = "/usb/library/$hash/files",
        releaseUrl = "", files = listOf(LibraryFile(2, "two.mkv", 1010, partBytes = 65)))
    private val another = tv.copy(infoHash = other, releaseUrl = "edition")

    private fun rows(vararg entries: LibraryEntry) = DownloadCatalog.local(entries.toList()) { it.startsWith(File("/tv")) }

    @Test fun oneTorrentCanSpanStorageWithoutMergingOtherEditions() {
        val rows = rows(tv, another, usb)
        assertEquals(listOf(hash, other), rows.map { it.id.hash })
        val first = rows.first()
        assertEquals(setOf(1, 2), first.status.files.keys)
        assertEquals(1260L, first.sizeBytes)
        assertTrue(first.status.mixedStorage)
        assertEquals("release", first.releaseUrl)
        assertFalse(rows.last().status.mixedStorage)
        assertEquals(SaveTarget.TV, rows.last().status.target)
        assertTrue(rows().isEmpty())
    }

    @Test fun legacyRowsRemainAddressableWithoutBookmarksOrHistory() {
        val item = rows(usb).single()
        assertTrue(usb.matchesRelease(item.releaseUrl))
        assertFalse(usb.matchesRelease(""))
        assertFalse(usb.matchesRelease("Same"))
        assertFalse(another.matchesRelease(item.releaseUrl))
        assertEquals(SaveTarget.USB, item.status.target)
    }

    @Test fun nodeCopiesAreDistinctAndUnresolvedMetadataDoesNotHideAnActiveTorrent() {
        val transfer = NodeTransfer(hash, 0.7, "downloading", listOf(NodeFile(1, 4)), "Same")
        val response = NodeDownloads(listOf(
            transfer, transfer.copy(hash = other, files = emptyList()), transfer.copy(hash = "../bad"),
        ))
        val remote = DownloadCatalog.remote("node", response) { if (it == hash) "release" else null }
        assertEquals(2, remote.size)
        assertNotEquals(rows(tv).single().id, remote.last().id)
        assertEquals("release", remote.last().releaseUrl)
        assertEquals(70, remote.last().status.total.percent)
        assertEquals(TransferPhase.PREPARING, remote.first().status.total.phase)
        assertEquals(downloadUrl(other), remote.first().releaseUrl)
    }

    @Test fun clearOnlyUsesConfirmedIdsAndContinuesAfterDisconnectedDriveAndException() = runBlocking {
        val (first, second) = rows(tv, another)
        val third = second.copy(id = DownloadId(other, "node"))
        val calls = mutableListOf<DownloadId>()
        val failed = DownloadCatalog.remove(listOf(first, second, first, third)) { item ->
            calls += item.id
            when (item.id) {
                first.id -> TransferFailure.USB_MISSING
                second.id -> throw IOException()
                else -> null
            }
        }
        assertEquals(listOf(first.id, second.id, third.id), calls)
        assertEquals(mapOf(first.id to TransferFailure.USB_MISSING, second.id to TransferFailure.FAILED), failed)
    }

    @Test(expected = CancellationException::class)
    fun cancellationIsNotConvertedToADeletionFailure() = runBlocking<Unit> {
        DownloadCatalog.remove(rows(tv, another)) { throw CancellationException() }
    }
}
