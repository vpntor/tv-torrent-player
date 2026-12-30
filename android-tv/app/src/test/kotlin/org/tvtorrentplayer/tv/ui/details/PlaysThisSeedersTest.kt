package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaysThisSeedersTest {

    @Test
    fun blankHeadingReturnsTheHeading() {
        assertEquals("", PlaysThisSeeders.line("", "1138 seeders"))
    }

    @Test
    fun blankSeedersReturnsTheHeading() {
        assertEquals(
            "Plays this · 2.75 GB · H.264",
            PlaysThisSeeders.line("Plays this · 2.75 GB · H.264", ""),
        )
    }

    @Test
    fun whitespaceSeedersReturnsTheHeading() {
        assertEquals(
            "Plays this · 2.75 GB · H.264",
            PlaysThisSeeders.line("Plays this · 2.75 GB · H.264", "   "),
        )
    }

    @Test
    fun seedersFollowTheCodec() {
        assertEquals(
            "Plays this · 2.75 GB · H.264 · 1138 seeders",
            PlaysThisSeeders.line("Plays this · 2.75 GB · H.264", "1138 seeders"),
        )
    }
}
