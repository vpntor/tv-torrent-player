package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class AdvancedHeadingTest {

    @Test
    fun blankAddressStaysTheHeader() {
        assertEquals("Advanced", AdvancedHeading.line("Advanced", ""))
        assertEquals("Advanced", AdvancedHeading.line("Advanced", "   "))
    }

    @Test
    fun addressFollowsTheHeader() {
        assertEquals(
            "Advanced · 192.0.2.10",
            AdvancedHeading.line("Advanced", "192.0.2.10"),
        )
    }
}
