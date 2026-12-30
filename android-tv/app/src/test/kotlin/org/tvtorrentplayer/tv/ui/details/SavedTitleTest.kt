package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Test

class SavedTitleTest {

    @Test
    fun savedFalseReturnsTheHeading() {
        assertEquals("The Matrix", SavedTitle.line("The Matrix", "Saved", false))
    }

    @Test
    fun blankLabelReturnsTheHeading() {
        assertEquals("The Matrix", SavedTitle.line("The Matrix", "", true))
    }

    @Test
    fun whitespaceLabelReturnsTheHeading() {
        assertEquals("The Matrix", SavedTitle.line("The Matrix", "   ", true))
    }

    @Test
    fun savedTrueAppendsTheLabel() {
        assertEquals("The Matrix · Saved", SavedTitle.line("The Matrix", "Saved", true))
    }
}
