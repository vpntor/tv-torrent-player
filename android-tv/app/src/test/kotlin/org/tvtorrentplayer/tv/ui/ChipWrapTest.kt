package org.tvtorrentplayer.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ChipWrapTest {

    @Test
    fun chipsFillARowThenWrap() {
        assertEquals(
            listOf(listOf(0, 1), listOf(2)),
            ChipWrap.rows(listOf(100, 100, 100), maxWidth = 250, gap = 8),
        )
    }

    @Test
    fun aChipWiderThanTheRowStandsAlone() {
        assertEquals(
            listOf(listOf(0), listOf(1)),
            ChipWrap.rows(listOf(400, 80), maxWidth = 250, gap = 8),
        )
    }

    @Test
    fun noWidthKeepsOneRow() {
        assertEquals(listOf(listOf(0, 1)), ChipWrap.rows(listOf(10, 10), maxWidth = 0, gap = 8))
        assertEquals(emptyList<List<Int>>(), ChipWrap.rows(emptyList(), maxWidth = 200, gap = 8))
    }
}
