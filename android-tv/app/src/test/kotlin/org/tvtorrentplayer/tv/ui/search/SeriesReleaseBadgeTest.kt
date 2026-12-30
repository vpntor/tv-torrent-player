package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SeriesReleaseBadgeTest {

    @Test
    fun blankMarkReturnsTheCount() {
        assertEquals("3 releases", SeriesReleaseBadge.line("3 releases", ""))
    }

    @Test
    fun whitespaceMarkReturnsTheCount() {
        assertEquals("3 releases", SeriesReleaseBadge.line("3 releases", "   "))
    }

    @Test
    fun seasonMarkFollowsTheCount() {
        assertEquals("3 releases · S01", SeriesReleaseBadge.line("3 releases", "S01"))
    }
}
