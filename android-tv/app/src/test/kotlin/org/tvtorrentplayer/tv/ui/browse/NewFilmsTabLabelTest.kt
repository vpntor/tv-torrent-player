package org.tvtorrentplayer.tv.ui.browse

import org.junit.Assert.assertEquals
import org.junit.Test

class NewFilmsTabLabelTest {

    @Test
    fun zeroYearLeavesTheTab() {
        assertEquals("Films", NewFilmsTabLabel.line("Films", 0))
    }

    @Test
    fun negativeYearLeavesTheTab() {
        assertEquals("Films", NewFilmsTabLabel.line("Films", -1))
    }

    @Test
    fun year2026AppendsTheYear() {
        assertEquals("Films 2026", NewFilmsTabLabel.line("Films", 2026))
    }
}
