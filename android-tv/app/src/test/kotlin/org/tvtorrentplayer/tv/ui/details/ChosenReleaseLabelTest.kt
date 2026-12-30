package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Test

class ChosenReleaseLabelTest {

    @Test
    fun emptyNamesKeepPlaysThis() {
        assertEquals("Plays this", ChosenReleaseLabel.label("Plays this", emptyList()))
    }

    @Test
    fun missingCodecReplacesPlaysThis() {
        assertEquals("DTS-HD", ChosenReleaseLabel.label("Plays this", listOf("DTS-HD")))
    }

    @Test
    fun blankNamesKeepPlaysThis() {
        assertEquals("Plays this", ChosenReleaseLabel.label("Plays this", listOf(" ", "")))
    }
}
