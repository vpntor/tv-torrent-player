package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class ProxyHeadingTest {

    @Test
    fun blankStateStaysTheHeader() {
        assertEquals("Settings", ProxyHeading.line("Settings", ""))
        assertEquals("Settings", ProxyHeading.line("Settings", "   "))
    }

    @Test
    fun onFollowsTheHeader() {
        assertEquals("Settings · On", ProxyHeading.line("Settings", "On"))
    }
}
