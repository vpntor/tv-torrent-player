package org.tvtorrentplayer.tv.playback.tracks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackCodecRuleTest {

    @Test
    fun missingVideoBlocksAndNamesIt() {
        val verdict = PlaybackCodecRule.decide(
            videoMimes = listOf("video/avc"),
            audioMimes = listOf("audio/mp4a-latm"),
            advertisedDecoders = setOf("audio/mp4a-latm"),
        )
        val blocked = verdict as PlaybackCodecRule.Verdict.Blocked
        assertEquals(listOf("H.264"), blocked.missingCodecNames)
    }

    @Test
    fun allAudioCodecsMissingBlocksAndNamesThem() {
        val verdict = PlaybackCodecRule.decide(
            videoMimes = listOf("video/avc"),
            audioMimes = listOf("audio/vnd.dts", "audio/truehd"),
            advertisedDecoders = setOf("video/avc", "audio/mp4a-latm"),
        )
        val blocked = verdict as PlaybackCodecRule.Verdict.Blocked
        assertEquals(listOf("DTS", "TrueHD"), blocked.missingCodecNames)
    }

    @Test
    fun onePlayableAudioTrackAmongUnsupportedOnesIsAllowed() {
        val verdict = PlaybackCodecRule.decide(
            videoMimes = listOf("video/avc"),
            audioMimes = listOf("audio/vnd.dts", "audio/mp4a-latm", "audio/truehd"),
            advertisedDecoders = setOf("video/avc", "audio/mp4a-latm"),
        )
        val play = verdict as PlaybackCodecRule.Verdict.Play
        assertEquals(listOf("video/avc"), play.playableVideoMimes)
        assertEquals(listOf("audio/mp4a-latm"), play.playableAudioMimes)
    }

    @Test
    fun videoOnlyPlaysWhenTheVideoCodecIsAdvertised() {
        val verdict = PlaybackCodecRule.decide(
            videoMimes = listOf("video/hevc"),
            audioMimes = emptyList(),
            advertisedDecoders = setOf("video/hevc"),
        )
        val play = verdict as PlaybackCodecRule.Verdict.Play
        assertEquals(listOf("video/hevc"), play.playableVideoMimes)
        assertTrue(play.playableAudioMimes.isEmpty())
    }

    @Test
    fun advertisedAudioCodecIsAllowedEvenWhenAnotherFileWouldMissIt() {
        val verdict = PlaybackCodecRule.decide(
            videoMimes = listOf("video/avc"),
            audioMimes = listOf("audio/vnd.dts"),
            advertisedDecoders = setOf("video/avc", "audio/vnd.dts"),
        )
        assertTrue(verdict is PlaybackCodecRule.Verdict.Play)
    }

    @Test
    fun aacAliasMatchesTheAdvertisedDecoder() {
        assertTrue(
            PlaybackCodecRule.isDecodable(
                "audio/mp4a",
                setOf("audio/mp4a-latm"),
            ),
        )
    }

    @Test
    fun softwareDtsCorePlaysWithoutAHardwareDtsDecoder() {
        val advertised = PlaybackCodecRule.withSoftwareDecoders(
            setOf("video/avc", "audio/ac3", "audio/eac3"),
        )
        val verdict = PlaybackCodecRule.decide(
            videoMimes = listOf("video/avc"),
            audioMimes = listOf("audio/vnd.dts"),
            advertisedDecoders = advertised,
        )
        val play = verdict as PlaybackCodecRule.Verdict.Play
        assertEquals(listOf("audio/vnd.dts"), play.playableAudioMimes)
        assertTrue(PlaybackCodecRule.isDecodable("audio/ac3", advertised))
        assertFalse(PlaybackCodecRule.isDecodable("audio/truehd", advertised))
    }

    @Test
    fun softwareDecoderDoesNotClaimMasterAudioOrDtsX() {
        val advertised = PlaybackCodecRule.withSoftwareDecoders(setOf("video/avc"))
        assertFalse(PlaybackCodecRule.isDecodable("audio/vnd.dts.hd", advertised))
        assertFalse(PlaybackCodecRule.isDecodable("audio/vnd.dts.uhd;profile=p2", advertised))
        val verdict = PlaybackCodecRule.decide(
            videoMimes = listOf("video/avc"),
            audioMimes = listOf("audio/vnd.dts.hd"),
            advertisedDecoders = advertised,
        )
        val blocked = verdict as PlaybackCodecRule.Verdict.Blocked
        assertEquals(listOf("DTS-HD"), blocked.missingCodecNames)
    }

    @Test
    fun dtsExpressProfileIsPlayableAndNotTreatedAsMasterAudio() {
        val advertised = PlaybackCodecRule.withSoftwareDecoders(setOf("video/avc"))
        assertEquals(
            "audio/vnd.dts.express",
            PlaybackCodecRule.normalizeMime("audio/vnd.dts.hd;profile=lbr"),
        )
        assertTrue(
            PlaybackCodecRule.isDecodable("audio/vnd.dts.hd;profile=lbr", advertised),
        )
        val verdict = PlaybackCodecRule.decide(
            videoMimes = listOf("video/avc"),
            audioMimes = listOf("audio/vnd.dts.hd;profile=lbr"),
            advertisedDecoders = advertised,
        )
        assertTrue(verdict is PlaybackCodecRule.Verdict.Play)
    }

    @Test
    fun dtsCoreWithoutTheSoftwareDecoderStaysBlockedBesideAc3() {
        val advertised = setOf("video/avc", "audio/ac3")
        assertFalse(PlaybackCodecRule.isDecodable("audio/vnd.dts", advertised))
        val verdict = PlaybackCodecRule.decide(
            videoMimes = listOf("video/avc"),
            audioMimes = listOf("audio/vnd.dts", "audio/ac3"),
            advertisedDecoders = advertised,
        )
        val play = verdict as PlaybackCodecRule.Verdict.Play
        assertEquals(listOf("audio/ac3"), play.playableAudioMimes)
    }
}
