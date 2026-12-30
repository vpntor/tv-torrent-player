package org.tvtorrentplayer.tv.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalPlaybackPickTest {
    @Test
    fun completeFilePlaysFromDisk() {
        assertTrue(LocalPlaybackPick.isComplete(bytesOnDisk = 1000L, expectedBytes = 1000L))
        assertEquals(
            "/library/show/S01E01.mkv",
            LocalPlaybackPick.choose(
                localPath = "/library/show/S01E01.mkv",
                complete = true,
                streamUrl = "http://127.0.0.1:9/stream",
            ),
        )
    }

    @Test
    fun incompleteFileKeepsTheStream() {
        assertFalse(LocalPlaybackPick.isComplete(bytesOnDisk = 999L, expectedBytes = 1000L))
        assertFalse(LocalPlaybackPick.isComplete(bytesOnDisk = 1000L, expectedBytes = 0L))
        assertEquals(
            "http://127.0.0.1:9/stream",
            LocalPlaybackPick.choose(
                localPath = "/library/show/S01E01.mkv",
                complete = false,
                streamUrl = "http://127.0.0.1:9/stream",
            ),
        )
        assertEquals(
            "http://127.0.0.1:9/stream",
            LocalPlaybackPick.choose(
                localPath = null,
                complete = true,
                streamUrl = "http://127.0.0.1:9/stream",
            ),
        )
    }
}
