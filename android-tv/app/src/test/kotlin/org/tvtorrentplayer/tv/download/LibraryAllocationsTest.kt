package org.tvtorrentplayer.tv.download

import java.io.File
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class LibraryAllocationsTest {
    private val hash = "abcdef"
    private val tv = LibraryEntry(
        hash, "m", "Serial", "u", "/tv/library/$hash/files", "/tv/library/$hash/source.torrent",
        listOf(LibraryFile(0, "S01E01.mkv", 1000)),
    )
    private val usb = tv.copy(
        savePath = "/usb/library/$hash/files",
        torrentPath = "/usb/library/$hash/source.torrent",
        files = listOf(
            LibraryFile(1, "S01E02.mkv", 2000, partBytes = 1000, firstPart = 1),
            LibraryFile(2, "S01E03.mkv", 1500, partBytes = 1000, firstPart = 3),
        ),
    )

    @Test fun separateWritersForTheSameSeriesSurviveRestoringTheCatalog() {
        val json = Json.encodeToString(LibraryCatalog(listOf(tv, usb)))
        val restored = Json.decodeFromString<LibraryCatalog>(json).entries
        assertEquals(setOf(0, 1, 2), restored.savedIndexes(hash.uppercase()))
        assertEquals(tv, restored.forPlayback(hash, 0))
        assertEquals(usb, restored.forPlayback(hash, 1))
        assertEquals(usb, restored.forPlayback(hash, -1))
        assertNull(restored.forPlayback(hash, 3))
        assertNull(restored.forPlayback("other", 1))
        assertNotEquals(restored.first().key, restored.last().key)
        assertEquals(File("/tv"), restored.first().root)
        assertEquals(File("/usb"), restored.last().root)
        assertEquals(listOf(3), (0..3).filterNot { it in restored.savedIndexes(hash) })
    }

    @Test fun aFinishedEpisodeDoesNotHideTheNewUsbDownloadOrResetItsSpeed() {
        val meter = TransferMeter()
        fun read(now: Long, n: Long): TransferSnapshot {
            val older = meter.measure(tv, SaveTarget.TV, TransferSample(longArrayOf(1000), 0, 0, 0, true), now)
            val fresh = meter.measure(usb, SaveTarget.USB,
                TransferSample(longArrayOf(0, n, 0, n, 0), 900, 0, 1, false), now)
            return TransferSnapshot.combine(listOf(older, fresh))
        }
        read(0, 100)
        val status = read(1000, 600)
        assertTrue(status.mixedStorage)
        assertEquals(TransferPhase.SAVED, status.files.getValue(0).phase)
        assertEquals(TransferPhase.DOWNLOADING, status.total.phase)
        assertEquals(500L, status.files.getValue(1).rate)
        assertEquals(30, status.files.getValue(1).percent)
        assertEquals(40, status.files.getValue(2).percent)
        assertEquals(SaveTarget.USB, status.target)
    }

    @Test fun pendingRemovalSurvivesRestartWithoutLendingTheWriterBackToPlayback() {
        val pending = usb.copy(deletionPending = true)
        val json = Json.encodeToString(LibraryCatalog(listOf(tv, pending)))
        val restored = Json.decodeFromString<LibraryCatalog>(json).entries
        assertTrue(restored.last().deletionPending)
        assertFalse(restored.first().deletionPending)
        assertEquals(setOf(0, 1, 2), restored.savedIndexes(hash))
        assertNull(restored.forPlayback(hash, 1))
        assertEquals(tv, restored.forPlayback(hash, -1))
        assertEquals(setOf(0, 1, 2), DownloadCatalog.local(restored) { false }.single().status.files.keys)
    }

    @Test fun missingUsbLeavesTheTvEpisodeAccessible() {
        val stored = TransferSnapshot.pending(hash, SaveTarget.TV, listOf(0), TransferPhase.SAVED)
        val missing = TransferSnapshot.pending(hash, SaveTarget.USB, listOf(1, 2), TransferPhase.MISSING)
        val held = TransferSnapshot.combine(listOf(stored, missing))
        assertEquals(TransferPhase.MISSING, held.total.phase)
        assertEquals(TransferPhase.SAVED, held.files[0]?.phase)
        assertEquals(TransferPhase.MISSING, held.files[2]?.phase)
        assertFalse(TransferSnapshot.combine(listOf(stored)).mixedStorage)
    }
}
