package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeNodeCardLabelTest {

    @Test
    fun blankAddressStaysTheTitle() {
        assertEquals("Home node address", HomeNodeCardLabel.line("Home node address", ""))
    }

    @Test
    fun whitespaceAddressStaysTheTitle() {
        assertEquals("Home node address", HomeNodeCardLabel.line("Home node address", "   "))
    }

    @Test
    fun savedAddressReadsHomeNodeAddressDotAddress() {
        assertEquals(
            "Home node address · 192.0.2.10",
            HomeNodeCardLabel.line("Home node address", "192.0.2.10"),
        )
    }
}
