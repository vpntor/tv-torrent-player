package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class OfficialProxyLabelTest {

    @Test
    fun blankStateStaysTheTitle() {
        assertEquals(
            "RuTracker access proxy",
            OfficialProxyLabel.line("RuTracker access proxy", ""),
        )
    }

    @Test
    fun whitespaceStateStaysTheTitle() {
        assertEquals(
            "RuTracker access proxy",
            OfficialProxyLabel.line("RuTracker access proxy", "   "),
        )
    }

    @Test
    fun onReadsTheTitleWithOn() {
        assertEquals(
            "RuTracker access proxy · On",
            OfficialProxyLabel.line("RuTracker access proxy", "On"),
        )
    }

    @Test
    fun offReadsTheTitleWithOff() {
        assertEquals(
            "RuTracker access proxy · Off",
            OfficialProxyLabel.line("RuTracker access proxy", "Off"),
        )
    }
}
