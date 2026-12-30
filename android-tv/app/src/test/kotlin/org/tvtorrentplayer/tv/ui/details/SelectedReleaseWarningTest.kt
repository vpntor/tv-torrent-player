package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Test

class SelectedReleaseWarningTest {

    @Test
    fun oneMissingCodecReplacesTheGenericSentence() {
        assertEquals(
            "DTS-HD",
            SelectedReleaseWarning.text(
                listOf("DTS-HD"),
                "Format/codec is not supported by this TV.",
            ),
        )
    }

    @Test
    fun noNamesKeepTheGenericSentence() {
        assertEquals(
            "Format/codec is not supported by this TV.",
            SelectedReleaseWarning.text(
                emptyList(),
                "Format/codec is not supported by this TV.",
            ),
        )
    }

    @Test
    fun severalMissingCodecsAreJoined() {
        assertEquals(
            "DTS, HEVC",
            SelectedReleaseWarning.text(listOf("DTS", "HEVC"), "generic"),
        )
    }
}
