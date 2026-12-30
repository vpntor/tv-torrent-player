package org.tvtorrentplayer.tv.playback.tracks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tvtorrentplayer.tv.search.ReleaseMember

class PlayReleaseOrderTest {

    private val availableDecoders = setOf("video/avc", "video/mpeg2", "audio/mp4a-latm", "audio/ac3", "audio/eac3")

    @Test
    fun startsWithMostSeededCompatibleRelease() {
        val dts = release("Film AVC DTS", seeders = 40, bytes = 9_000_000_000L)
        val ac3 = release("Film AVC AC3", seeders = 12, bytes = 2_000_000_000L)
        val ordered = PlayReleaseOrder.order(listOf(dts, ac3), availableDecoders)
        assertEquals(ac3.url, ordered.first().url)
        assertEquals(dts.url, ordered.last().url)
        assertFalse(PlayReleaseOrder.startsOnUnsupported(ordered, availableDecoders))
    }

    @Test
    fun everyBlockedReleaseKeepsSeederOrderAndIsNamed() {
        val high = release("Film HEVC DTS", seeders = 30, bytes = 1L)
        val low = release("Film HEVC", seeders = 4, bytes = 1L)
        val ordered = PlayReleaseOrder.order(listOf(high, low), availableDecoders)
        assertEquals(listOf(high.url, low.url), ordered.map { it.url })
        assertTrue(PlayReleaseOrder.startsOnUnsupported(ordered, availableDecoders))
    }

    @Test
    fun noDecoderListLeavesTheSeederOrderAlone() {
        val dts = release("Film AVC DTS", seeders = 40, bytes = 1L)
        val ac3 = release("Film AVC AC3", seeders = 12, bytes = 1L)
        val ordered = PlayReleaseOrder.order(listOf(dts, ac3), emptySet())
        assertEquals(listOf(dts.url, ac3.url), ordered.map { it.url })
        assertFalse(PlayReleaseOrder.startsOnUnsupported(ordered, emptySet()))
    }

    private fun release(title: String, seeders: Int, bytes: Long) = ReleaseMember(
        url = "https://rutracker.org/forum/viewtopic.php?t=$seeders",
        titleRaw = title,
        sizeBytes = bytes,
        seeders = seeders,
        leechers = 0,
        qualityTags = emptyList(),
        record = null,
        normalizeError = null,
    )
}
