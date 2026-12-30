package org.tvtorrentplayer.tv.codec

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import org.junit.Assert.*
import org.junit.Test
import org.tvtorrentplayer.tv.playback.tracks.PlayReleaseOrder
import org.tvtorrentplayer.tv.search.ReleaseMember

class VideoProfileTest {
    private val movie = ReleaseMember("movie", "Film [BDRip] [1080p]", 12_096_678_734L, 152, 1, emptyList(), null, null)

    @Test fun actualProfileIsDifferentFromOrdinaryAvc() {
        assertTrue(VideoProfile.isHigh10("video/avc", "avc1.6E0033"))
        assertTrue(VideoProfile.isHigh10("video/avc", "avc3.110.51"))
        assertFalse(VideoProfile.isHigh10("video/avc", "avc1.640033"))
        assertFalse(VideoProfile.isHigh10("video/hevc", "hvc1.2.4.L153"))
    }

    @Test fun advertisedAvcDoesNotMakeARejectedProfilePlayable() {
        val failed = PlaybackException.ERROR_CODE_DECODING_FAILED
        assertEquals("H.264 High 10", VideoProfile.rejectedFormat(
            "video/avc", "avc1.6E0033", failed, C.FORMAT_EXCEEDS_CAPABILITIES,
        ))
        assertNull(VideoProfile.rejectedFormat("video/avc", "avc1.640033", failed, C.FORMAT_HANDLED))
        assertNull(VideoProfile.rejectedFormat("audio/ac3", null, failed, C.FORMAT_UNSUPPORTED_SUBTYPE))
        assertNull(VideoProfile.rejectedFormat("video/avc", null,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, C.FORMAT_EXCEEDS_CAPABILITIES))
    }

    @Test fun titlesWithoutDefiniteEvidenceStayAvailable() {
        fun named(title: String) = VideoProfile.namedHigh10(movie.copy(titleRaw = title))
        assertTrue(named("Film Hi10P"))
        assertTrue(named("Film x264 10-bit"))
        assertTrue(named("Film AVC High 10"))
        assertFalse(named("Film HEVC Main 10-bit"))
        assertFalse(named("Film x265 10bit"))
        assertFalse(named("Film HDR10 1080p"))
        assertFalse(named("Film [10bit]"))
        assertFalse(VideoProfile.namedHigh10(movie))
    }

    @Test fun onlyTheFailedReleaseOnThisDeviceIsSkipped() {
        val other = movie.copy(url = "other", titleRaw = "Film WEB-DL 1080p", seeders = 69, sizeBytes = 3_903_654_400L)
        val rejected = VideoProfile.cacheKey(movie, "tv")
        val results = PlayReleaseOrder.order(listOf(movie, other), setOf("video/avc")) {
            if (VideoProfile.cacheKey(it, "tv") == rejected) VideoProfile.HIGH_10 else null
        }
        assertEquals(listOf(other, movie), results)
        assertNotEquals(rejected, VideoProfile.cacheKey(movie, "updated"))
        assertNotEquals(rejected, VideoProfile.cacheKey(movie.copy(sizeBytes = 42), "tv"))
        assertNull(VideoProfile.cacheKey(movie.copy(url = ""), "tv"))
    }
}
