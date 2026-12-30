package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CanPlayHeadingTest {

    @Test
    fun zeroReturnsNull() {
        assertNull(CanPlayHeading.line("Can play", 0))
    }

    @Test
    fun negativeReturnsNull() {
        assertNull(CanPlayHeading.line("Can play", -1))
    }

    @Test
    fun twoNamesThePlayableCount() {
        assertEquals("Can play · 2", CanPlayHeading.line("Can play", 2))
    }
}
