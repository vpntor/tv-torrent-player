package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayButtonLabelTest {

    @Test
    fun missingCodecReplacesThePlayLabel() {
        assertEquals(
            "DTS-HD",
            PlayButtonLabel.label("Play \u00b7 BDRip", listOf("DTS-HD")),
        )
    }

    @Test
    fun playableReleaseKeepsThePlayLabel() {
        assertEquals("Play", PlayButtonLabel.label("Play", emptyList()))
    }

    @Test
    fun severalMissingCodecsAreJoined() {
        assertEquals(
            "DTS, HEVC",
            PlayButtonLabel.label("Play \u00b7 NTSC", listOf("DTS", "HEVC")),
        )
    }
}
