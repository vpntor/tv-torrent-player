package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HiddenHeadingTest {

    @Test
    fun zeroReturnsNull() {
        assertNull(HiddenHeading.line("Hidden", 0))
    }

    @Test
    fun negativeReturnsNull() {
        assertNull(HiddenHeading.line("Hidden", -1))
    }

    @Test
    fun thirtySevenNamesTheHiddenCount() {
        assertEquals("Hidden · 37", HiddenHeading.line("Hidden", 37))
    }
}
