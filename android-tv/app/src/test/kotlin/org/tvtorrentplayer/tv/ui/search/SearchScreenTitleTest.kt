package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchScreenTitleTest {

    @Test
    fun blankQueryKeepsTheAppName() {
        assertEquals(
            "TV Torrent Player",
            SearchScreenTitle.line("TV Torrent Player", "Results", ""),
        )
    }

    @Test
    fun chernobylQueryReturnsTheResultsLine() {
        assertEquals(
            "Results · чернобыль · 15",
            SearchScreenTitle.line(
                "TV Torrent Player",
                "Results · чернобыль · 15",
                "чернобыль",
            ),
        )
    }

    @Test
    fun spacesAreBlank() {
        assertEquals(
            "TV Torrent Player",
            SearchScreenTitle.line("TV Torrent Player", "Results · чернобыль · 15", "   "),
        )
    }
}
