package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StorageGuardTest {
    @Test
    fun savesRespectTheAndroidFloorAndUsbHeadroom() {
        val m = 1L shl 20
        assertEquals(384 * m, StorageGuard.downloadReserve(480 * m, removable = false))
        assertEquals(512 * m, StorageGuard.downloadReserve(1024 * m, removable = false))
        assertEquals(64 * m, StorageGuard.downloadReserve(500 * m, removable = true))
        assertEquals(512 * m, StorageGuard.downloadReserve(100L shl 30, removable = true))
        assertTrue(StorageGuard.fitsUsb(436 * m, 500 * m))
        assertFalse(StorageGuard.fitsUsb(436 * m + 1, 500 * m))
        assertFalse(StorageGuard.fitsUsb(0L, 500 * m))
        assertFalse(StorageGuard.fitsUsb(1L, 1L))
    }

    @Test
    fun allowsFilmLargerThanTheDiskWhenTheStreamWindowFits() {
        val available = 2L * 1024 * 1024 * 1024
        val size = 12L * 1024 * 1024 * 1024
        assertFalse(StorageGuard.isTooLargeForTv(size, available))
    }

    @Test
    fun blocksWhenEvenTheSmallestWindowDoesNotFit() {
        val available = 64L * 1024 * 1024
        val size = 12L * 1024 * 1024 * 1024
        assertTrue(StorageGuard.isTooLargeForTv(size, available))
    }

    @Test
    fun allowsALargeFilmByShrinkingTheWindow() {
        val available = 200L * 1024 * 1024
        val size = 12L * 1024 * 1024 * 1024
        assertFalse(StorageGuard.isTooLargeForTv(size, available))
    }

    @Test
    fun allowsSmallFileOnALargeDisk() {
        val available = 10_000_000_000L
        val size = 700_000_000L
        assertFalse(StorageGuard.isTooLargeForTv(size, available))
    }

    @Test
    fun downloadsTheWholeFileWhenItFits() {
        val available = 8L * 1024 * 1024 * 1024
        val size = 700L * 1024 * 1024
        assertTrue(StorageGuard.keepsWholeFile(size, available))
        assertEquals(size, StorageGuard.aheadBytes(size, available))
    }

    @Test
    fun playbackDirectoryIsNotThePurgeableCache() {
        val files = File("/data/user/0/org.tvtorrentplayer.tv/files")
        val cache = File("/data/user/0/org.tvtorrentplayer.tv/cache")
        val play = StorageGuard.playbackDirectory(files)
        assertEquals(File(files, "torrent-play"), play)
        assertFalse(play.path.startsWith(cache.path))
    }

    @Test
    fun shrinksTheCacheToTheFreeBudget() {
        val available = 2L * 1024 * 1024 * 1024
        val size = 12L * 1024 * 1024 * 1024
        assertFalse(StorageGuard.keepsWholeFile(size, available))
        val expected = StorageGuard.streamBudgetBytes(available) - PlaybackTuning.STREAM_KEEP_BEHIND_BYTES
        assertEquals(expected, StorageGuard.aheadBytes(size, available))
    }

    @Test fun usbAdmitsTheEntireFilmEvenWhenTheTvOnlyFitsAWindow() {
        val film = 3_903_654_400L
        val usb = 11L shl 30
        val tv = 1L shl 30
        assertTrue(StorageGuard.aheadBytes(film, tv) in 1 until film)
        assertTrue(StorageGuard.fitsUsb(film, usb))
        assertFalse(StorageGuard.fitsUsb(film, film))
        assertEquals(File("/usb/torrent-play"), StorageGuard.playbackDirectory(File("/usb")))
    }
}
