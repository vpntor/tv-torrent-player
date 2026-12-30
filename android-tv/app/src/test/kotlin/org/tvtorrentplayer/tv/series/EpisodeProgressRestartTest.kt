package org.tvtorrentplayer.tv.series

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class EpisodeProgressRestartTest {
    @Test
    fun restartClearsThatFileToZeroAndLeavesTheOther() {
        val file = File.createTempFile("episode-progress", ".json")
        file.deleteOnExit()
        val store = EpisodeProgressStore(file)
        store.remember(
            infoHash = "ABC",
            fileIndex = 1,
            positionMs = 10_000L,
            durationMs = 100_000L,
            releaseUrl = "http://rel",
            playbackByte = 1_000L,
            fileSizeBytes = 9_000L,
        )
        store.remember(
            infoHash = "ABC",
            fileIndex = 2,
            positionMs = 50_000L,
            durationMs = 100_000L,
            releaseUrl = "http://rel",
            playbackByte = 4_000L,
            fileSizeBytes = 9_000L,
        )
        store.restart("ABC", 2, "http://rel")

        val kept = store.point("abc", 1)
        assertEquals(10_000L, kept?.positionMs)
        assertEquals(1_000L, kept?.playbackByte)

        val restarted = store.point("abc", 2)
        assertEquals(0L, restarted?.positionMs)
        assertNull(restarted?.playbackByte)
        assertEquals(100_000L, restarted?.durationMs)

        val reloaded = EpisodeProgressStore(file)
        assertEquals(0L, reloaded.point("abc", 2)?.positionMs)
        val start = EpisodeWatchProgress.nextStart(
            listOf(EpisodeSlot(1, 1, 1), EpisodeSlot(2, 1, 2)),
            reloaded.points("abc"),
        )
        assertEquals(EpisodeStart(fileIndex = 2, positionMs = 0L), start)
    }
}
