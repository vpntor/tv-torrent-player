package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RiskyHeadingTest {

    @Test
    fun zeroReturnsNull() {
        assertNull(RiskyHeading.line("Under 50 seeders", 0))
    }

    @Test
    fun negativeReturnsNull() {
        assertNull(RiskyHeading.line("Under 50 seeders", -1))
    }

    @Test
    fun fourNamesTheRiskyCount() {
        assertEquals("Under 50 seeders · 4", RiskyHeading.line("Under 50 seeders", 4))
    }
}
