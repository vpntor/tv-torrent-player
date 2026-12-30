package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceCodecLineTest {

    @Test
    fun emptyInputIsEmpty() {
        assertEquals("", DeviceCodecLine.names(emptyList()))
    }

    @Test
    fun avcAc3AndAacFollowPreferredOrder() {
        assertEquals(
            "H.264, AAC, AC-3",
            DeviceCodecLine.names(listOf("video/avc", "audio/ac3", "audio/mp4a-latm")),
        )
    }

    @Test
    fun rawMpeg2MimeIsDropped() {
        assertEquals("", DeviceCodecLine.names(listOf("video/mpeg2")))
    }

    @Test
    fun duplicateAvcAppearsOnce() {
        assertEquals("H.264", DeviceCodecLine.names(listOf("video/avc", "video/avc")))
    }

    @Test
    fun otherNamesFollowPreferredInFirstSeenOrder() {
        assertEquals(
            "H.264, alaw, pcm",
            DeviceCodecLine.names(listOf("alaw", "video/avc", "pcm", "alaw", "video/mpeg2")),
        )
    }
}
