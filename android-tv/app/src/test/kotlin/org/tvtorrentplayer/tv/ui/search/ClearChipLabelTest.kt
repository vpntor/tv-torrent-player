package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class ClearChipLabelTest {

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
        assertEquals("Clear · 2", ClearChipLabel.line("Clear", 2))
    }
}
