package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayableHeadingTest {

    @Test
    fun zeroReturnsNull() {
        assertNull(PlayableHeading.line("Plays this", 0))
    }

    @Test
    fun negativeReturnsNull() {
        assertNull(PlayableHeading.line("Plays this", -1))
    }

    @Test
    fun twoNamesThePlayableCount() {
        assertEquals("Plays this · 2", PlayableHeading.line("Plays this", 2))
    }
}
