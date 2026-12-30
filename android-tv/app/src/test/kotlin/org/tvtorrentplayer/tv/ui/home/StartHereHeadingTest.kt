package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class StartHereHeadingTest {

    @Test
    fun blankActionReturnsTheHeader() {
        assertEquals("Start here", StartHereHeading.line("Start here", ""))
    }

    @Test
    fun whitespaceActionReturnsTheHeader() {
        assertEquals("Start here", StartHereHeading.line("Start here", "   "))
    }

    @Test
    fun actionFollowsTheHeader() {
        assertEquals("Start here · Open Search", StartHereHeading.line("Start here", "Open Search"))
    }
}
