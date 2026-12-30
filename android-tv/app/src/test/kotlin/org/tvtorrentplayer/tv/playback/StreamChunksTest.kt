package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamChunksTest {

    @Test
    fun chunkStaysPositiveWhenTheUnreadTailIsAMultipleOfFourGiB() {
        val fileSize = 26_043_075_756L
        val stallOffset = fileSize % (1L shl 32)
        val remaining = fileSize - stallOffset
        assertEquals(273_271_980L, stallOffset)
        assertEquals(0, remaining.toInt())
        val chunk = StreamChunks.nextChunkSize(remaining)
        assertEquals(StreamChunks.MAX_CHUNK, chunk)
        assertTrue(chunk > 0)
    }

    @Test
    fun chunkIsTheUnreadTailWhenThatTailIsSmallerThanTheCap() {
        assertEquals(100, StreamChunks.nextChunkSize(100))
        assertEquals(0, StreamChunks.nextChunkSize(0))
    }
}
