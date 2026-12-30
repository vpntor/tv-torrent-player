package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Test

class CanPlayCodecTest {

    @Test
    fun blankHeadingReturnsTheHeading() {
        assertEquals("", CanPlayCodec.line("", "H.264"))
    }

    @Test
    fun blankCodecReturnsTheHeading() {
        assertEquals("Can play · 3", CanPlayCodec.line("Can play · 3", ""))
    }

    @Test
    fun whitespaceCodecReturnsTheHeading() {
        assertEquals("Can play · 3", CanPlayCodec.line("Can play · 3", "   "))
    }

    @Test
    fun codecFollowsThePlayableCount() {
        assertEquals(
            "Can play · 3 · H.264",
            CanPlayCodec.line("Can play · 3", "H.264"),
        )
    }
}
