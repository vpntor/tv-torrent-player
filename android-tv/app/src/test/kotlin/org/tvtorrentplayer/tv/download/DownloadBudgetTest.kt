package org.tvtorrentplayer.tv.download

import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.tvtorrentplayer.tv.playback.StreamChunks

class DownloadBudgetTest {
    @Test
    fun automaticPlaybackAndDownloadsAlwaysAgreeOnTheMountedVolume() {
        for (stored in listOf(null, "", "auto", "unknown")) {
            for (window in listOf(true, false)) {
                assertEquals(SaveTarget.USB, SaveTargetChoice.playback(stored, true, window))
                assertEquals(SaveTarget.TV, SaveTargetChoice.playback(stored, false, window))
            }
            for (mounted in listOf(true, false)) {
                assertEquals(SaveTargetChoice.resolve(stored, mounted), SaveTargetChoice.playback(stored, mounted))
            }
        }
    }

    @Test
    fun mountedButInaccessibleUsbNeverRedirectsBufferOrSaveToTv() {
        val tv = File("/data/app")
        val usb = File("/storage/B4CB-3292/app")
        for (playback in listOf(true, false)) {
            fun pick(choice: String, root: File?, mounted: Boolean) =
                MediaDestination.choose(choice, playback, tv, root, mounted)
            assertEquals(MediaDestination(SaveTarget.USB, usb), pick("", usb, true))
            assertEquals(MediaDestination(SaveTarget.USB, null), pick("", null, true))
            assertEquals(MediaDestination(SaveTarget.USB, null), pick("usb", null, false))
            assertEquals(MediaDestination(SaveTarget.TV, tv), pick("", null, false))
            assertEquals(MediaDestination(SaveTarget.TV, tv), pick("tv", usb, true))
        }
    }

    @Test
    fun manualTargetsArePreserved() {
        assertEquals(SaveTarget.USB, SaveTargetChoice.playback("usb", false))
        assertEquals(SaveTarget.TV, SaveTargetChoice.playback("tv", true, false))
        assertEquals(SaveTarget.TV, SaveTargetChoice.playback("home_node", true, true))
        assertEquals(SaveTarget.USB, SaveTargetChoice.playback("home_node", true, false))
        assertEquals(SaveTarget.HOME_NODE, SaveTargetChoice.resolve("home_node", true))
    }

    @Test
    fun repeatSaveMayUpgradeButNeverDowngradesAnExistingDownload() {
        val first = LibraryFile(0, "a.mkv", 9000, 5000, 2500)
        val second = LibraryFile(1, "b.mkv", 2000)
        val full = first.copy(storeBytes = 0, resumeByte = 0)
        val enlarged = first.copy(storeBytes = 7000)
        assertEquals(listOf(full, second), DownloadBudget.merge(listOf(first, second), listOf(full)))
        assertEquals(listOf(full, second), DownloadBudget.merge(listOf(full), listOf(first, second)))
        assertEquals(listOf(enlarged), DownloadBudget.merge(listOf(first), listOf(enlarged)))
        assertEquals(listOf(first), DownloadBudget.merge(listOf(first), listOf(first.copy(storeBytes = 4000))))
    }

    @Test
    fun usbIsPreferredOnlyForAutomaticStorage() {
        assertEquals(SaveTarget.USB, SaveTargetChoice.resolve("", true))
        assertEquals(SaveTarget.TV, SaveTargetChoice.resolve(null, false))
        assertEquals(SaveTarget.TV, SaveTargetChoice.resolve("tv", true))
        assertEquals(SaveTarget.USB, SaveTargetChoice.resolve("usb", false))
        assertEquals(SaveTarget.HOME_NODE, SaveTargetChoice.resolve("home_node", true))
    }

    @Test
    fun sparseLengthDoesNotProveAFileCanBePlayedDirectly() {
        assertFalse(DownloadBudget.verifiedFile(9999, 9999, 5300))
        assertFalse(DownloadBudget.verifiedFile(9999, 5300, 9999))
        assertTrue(DownloadBudget.verifiedFile(9999, 9999, 9999))
        assertEquals(4699L, DownloadBudget.outstanding(9999, 0, 5300))
        assertEquals(1200L, DownloadBudget.outstanding(9999, 6500, 5300))
        assertEquals(0L, DownloadBudget.outstanding(9999, 6500, 6600))
    }

    @Test
    fun unalignedReadStopsBeforeNeighborEvenAboveFourGiB() {
        assertEquals(1, StreamChunks.verifiedChunk(1L shl 33, 1048576, 1048575))
        assertEquals(StreamChunks.MAX_CHUNK, StreamChunks.verifiedChunk(1L shl 32, 1048576, 0))
        assertEquals(22, StreamChunks.verifiedChunk(22, 1048576, 0))
        assertEquals(0, StreamChunks.verifiedChunk(0, 1048576, 0))
    }
}
