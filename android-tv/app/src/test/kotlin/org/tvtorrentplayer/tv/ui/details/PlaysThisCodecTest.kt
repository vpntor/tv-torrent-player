package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaysThisCodecTest {

    @Test
    fun blankHeadingReturnsTheHeading() {
        assertEquals("", PlaysThisCodec.line("", "H.264"))
    }

    @Test
    fun blankCodecReturnsTheHeading() {
        assertEquals("Plays this · 2.75 GB", PlaysThisCodec.line("Plays this · 2.75 GB", ""))
    }

    @Test
    fun whitespaceCodecReturnsTheHeading() {
        assertEquals("Plays this · 2.75 GB", PlaysThisCodec.line("Plays this · 2.75 GB", "   "))
    }

    @Test
    fun codecFollowsTheSize() {
        assertEquals(
            "Plays this · 2.75 GB · H.264",
            PlaysThisCodec.line("Plays this · 2.75 GB", "H.264"),
        )
    }
}
