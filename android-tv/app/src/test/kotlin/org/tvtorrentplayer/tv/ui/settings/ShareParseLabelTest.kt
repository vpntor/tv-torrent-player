package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class ShareParseLabelTest {

    @Test
    fun blankStateReturnsTheTitle() {
        assertEquals(
            "Share parse knowledge",
            ShareParseLabel.line("Share parse knowledge", ""),
        )
    }

    @Test
    fun whitespaceStateReturnsTheTitle() {
        assertEquals(
            "Share parse knowledge",
            ShareParseLabel.line("Share parse knowledge", "   "),
        )
    }

    @Test
    fun offAppendsTheState() {
        assertEquals(
            "Share parse knowledge · Off",
            ShareParseLabel.line("Share parse knowledge", "Off"),
        )
    }
}
