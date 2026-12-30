package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeNodeToggleLabelTest {

    @Test
    fun blankStateReturnsTheTitle() {
        assertEquals(
            "Search via home node",
            HomeNodeToggleLabel.line("Search via home node", ""),
        )
    }

    @Test
    fun whitespaceStateReturnsTheTitle() {
        assertEquals(
            "Search via home node",
            HomeNodeToggleLabel.line("Search via home node", "   "),
        )
    }

    @Test
    fun offAppendsTheState() {
        assertEquals(
            "Search via home node · Off",
            HomeNodeToggleLabel.line("Search via home node", "Off"),
        )
    }
}
