package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaysThisLeechersTest {

    @Test
    fun blankHeadingReturnsTheHeading() {
        assertEquals("", PlaysThisLeechers.line("", "19 leechers"))
    }

    @Test
    fun blankLeechersReturnsTheHeading() {
        assertEquals(
            "Plays this · 2.75 GB · H.264 · 1138 seeders",
            PlaysThisLeechers.line("Plays this · 2.75 GB · H.264 · 1138 seeders", ""),
        )
    }

    @Test
    fun whitespaceLeechersReturnsTheHeading() {
        assertEquals(
            "Plays this · 2.75 GB · H.264 · 1138 seeders",
            PlaysThisLeechers.line("Plays this · 2.75 GB · H.264 · 1138 seeders", "   "),
        )
    }

    @Test
    fun leechersFollowTheSeeders() {
        assertEquals(
            "Plays this · 2.75 GB · H.264 · 1138 seeders · 19 leechers",
            PlaysThisLeechers.line("Plays this · 2.75 GB · H.264 · 1138 seeders", "19 leechers"),
        )
    }
}
