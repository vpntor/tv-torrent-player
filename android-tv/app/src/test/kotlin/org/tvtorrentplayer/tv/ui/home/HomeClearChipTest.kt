package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test
import org.tvtorrentplayer.tv.ui.search.ClearChipLabel

class HomeClearChipTest {

    @Test
    fun zeroCountLeavesTheWord() {
        assertEquals("Clear", ClearChipLabel.line("Clear", 0))
    }

    @Test
    fun negativeCountLeavesTheWord() {
        assertEquals("Clear", ClearChipLabel.line("Clear", -1))
    }

    @Test
    fun twoAppendsTheNumber() {
        assertEquals("Clear \u00B7 2", ClearChipLabel.line("Clear", 2))
    }
}
