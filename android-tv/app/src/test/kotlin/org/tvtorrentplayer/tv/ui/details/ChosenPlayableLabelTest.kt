package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Test

class ChosenPlayableLabelTest {

    @Test
    fun blankSizeReturnsPlaysThis() {
        assertEquals("Plays this", ChosenPlayableLabel.line("Plays this", ""))
    }

    @Test
    fun whitespaceSizeReturnsPlaysThis() {
        assertEquals("Plays this", ChosenPlayableLabel.line("Plays this", "   "))
    }

    @Test
    fun sizeNamesTheFile() {
        assertEquals("Plays this · 2.75 GB", ChosenPlayableLabel.line("Plays this", "2.75 GB"))
    }
}
