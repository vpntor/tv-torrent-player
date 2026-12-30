package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UnsupportedHeadingTest {

    @Test
    fun zeroReturnsNull() {
        assertNull(UnsupportedHeading.line("Cannot play", 0))
    }

    @Test
    fun negativeReturnsNull() {
        assertNull(UnsupportedHeading.line("Cannot play", -1))
    }

    @Test
    fun oneNamesTheUnsupportedCount() {
        assertEquals("Cannot play · 1", UnsupportedHeading.line("Cannot play", 1))
    }
}
