package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tvtorrentplayer.tv.playback.tracks.ReleaseListCodecSplit
import org.tvtorrentplayer.tv.search.ReleaseMember

class MissingCodecLabelTest {

    @Test
    fun lineWithNoNamesIsNull() {
        assertNull(MissingCodecLabel.line(emptyList()))
    }

    @Test
    fun lineJoinsCodecNames() {
        assertEquals("DTS, HEVC", MissingCodecLabel.line(listOf("DTS", "HEVC")))
    }

    @Test
    fun dtsInTheTitleIsNamedWhenTheTvLacksDts() {
        val member = ReleaseMember(
            url = "https://rutracker.org/forum/viewtopic.php?t=1",
            titleRaw = "Film (2010) DTS",
            sizeBytes = 1_000_000_000L,
            seeders = 4,
            leechers = 0,
            qualityTags = emptyList(),
            record = null,
            normalizeError = null,
        )
        val names = ReleaseListCodecSplit.missingDisplayNames(
            member,
            setOf("video/avc", "audio/mp4a-latm"),
        )
        assertTrue(names.contains("DTS"))
    }
}
