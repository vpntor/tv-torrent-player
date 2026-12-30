package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchResultsHeadingTest {

    @Test
    fun blankQueryReturnsTheHeader() {
        assertEquals("Results", SearchResultsHeading.line("Results", "", 0))
        assertEquals("Results", SearchResultsHeading.line("Results", "   ", -1))
    }

    @Test
    fun paddedQueryFollowsTheHeader() {
        assertEquals(
            "Results · чернобыль",
            SearchResultsHeading.line("Results", " чернобыль ", 0),
        )
    }

    @Test
    fun queryAndCountFollowTheHeader() {
        assertEquals(
            "Results · чернобыль · 4",
            SearchResultsHeading.line("Results", " чернобыль ", 4),
        )
    }

    @Test
    fun blankQueryWithCountOmitsTheQuery() {
        assertEquals("Results · 4", SearchResultsHeading.line("Results", "", 4))
        assertEquals("Results · 4", SearchResultsHeading.line("Results", "   ", 4))
    }
}
