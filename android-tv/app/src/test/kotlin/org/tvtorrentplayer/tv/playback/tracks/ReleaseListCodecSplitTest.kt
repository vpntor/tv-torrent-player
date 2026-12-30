package org.tvtorrentplayer.tv.playback.tracks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tvtorrentplayer.tv.search.ReleaseMember

class ReleaseListCodecSplitTest {

    private val thisShapeOfDecoders = setOf("video/avc", "audio/mp4a-latm", "audio/ac3", "audio/eac3")

    @Test
    fun supportedReleaseStaysAboveAnUnsupportedOne() {
        val hevc = release("Film (2010) HEVC DTS-HD MA", seeders = 40)
        val avc = release("Film (2010) BDRip", seeders = 4).copy(qualityTags = listOf("BDRip", "x264", "AAC"))
        val split = ReleaseListCodecSplit.split(listOf(hevc, avc), thisShapeOfDecoders)
        assertEquals(listOf(avc), split.playable)
        assertEquals(listOf(hevc), split.unsupported)
        val shown = split.playable + split.unsupported
        assertTrue(shown.indexOf(avc) < shown.indexOf(hevc))
    }

    @Test
    fun unnamedCodecStaysInTheTopGroup() {
        val unnamed = release("Film (2010) BDRip 1080p", seeders = 2)
        val unknownToken = release("Film (2010) WEB-DL SuperCodec", seeders = 7)
        val hevc = release("Film (2010) HEVC", seeders = 9)
        val split = ReleaseListCodecSplit.split(
            listOf(hevc, unknownToken, unnamed),
            thisShapeOfDecoders,
        )
        assertEquals(listOf(unknownToken, unnamed), split.playable)
        assertEquals(listOf(hevc), split.unsupported)
    }

    @Test
    fun decisionUsesSuppliedDecoderSet() {
        val hevc = release("Film (2010) HEVC", seeders = 3)
        val without = ReleaseListCodecSplit.split(listOf(hevc), setOf("video/avc"))
        val withHevc = ReleaseListCodecSplit.split(listOf(hevc), setOf("video/hevc"))
        assertTrue(without.playable.isEmpty())
        assertEquals(listOf(hevc), without.unsupported)
        assertEquals(listOf(hevc), withHevc.playable)
        assertTrue(withHevc.unsupported.isEmpty())
    }

    @Test
    fun eachGroupKeepsIncomingSeederOrder() {
        val hevcHigh = release("A HEVC", seeders = 50)
        val avcHigh = release("B AVC AAC", seeders = 20)
        val hevcLow = release("C HEVC", seeders = 8)
        val avcLow = release("D AVC AC3", seeders = 3)
        val split = ReleaseListCodecSplit.split(
            listOf(hevcHigh, avcHigh, hevcLow, avcLow),
            thisShapeOfDecoders,
        )
        assertEquals(listOf(avcHigh, avcLow), split.playable)
        assertEquals(listOf(hevcHigh, hevcLow), split.unsupported)
    }

    @Test
    fun softwareDtsPlaysACoreReleaseAndLeavesMasterAudioUnsupported() {
        val core = release("Film AVC DTS", seeders = 3)
        val master = release("Film AVC DTS-HD MA", seeders = 9)
        val advertised = PlaybackCodecRule.withSoftwareDecoders(setOf("video/avc", "audio/ac3"))
        val split = ReleaseListCodecSplit.split(listOf(master, core), advertised)
        assertEquals(listOf(core), split.playable)
        assertEquals(listOf(master), split.unsupported)
        assertEquals(listOf("DTS-HD"), ReleaseListCodecSplit.missingDisplayNames(master, advertised))
    }

    @Test
    fun onePlayableAudioTrackKeepsTheReleaseAboveADtsOnlyRelease() {
        val mixed = release("Film AVC AAC DTS", seeders = 6)
        val dtsOnly = release("Film AVC DTS", seeders = 12)
        val split = ReleaseListCodecSplit.split(listOf(dtsOnly, mixed), thisShapeOfDecoders)
        assertEquals(listOf(mixed), split.playable)
        assertEquals(listOf(dtsOnly), split.unsupported)
    }

    private fun release(title: String, seeders: Int) = ReleaseMember(
        url = "https://rutracker.org/forum/viewtopic.php?t=$seeders",
        titleRaw = title,
        sizeBytes = 1_000_000_000L,
        seeders = seeders,
        leechers = 0,
        qualityTags = emptyList(),
        record = null,
        normalizeError = null,
    )
}
