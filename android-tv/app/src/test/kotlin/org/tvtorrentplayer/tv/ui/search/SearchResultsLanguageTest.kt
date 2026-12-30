package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchResultsLanguageTest {

    @Test
    fun blankLanguageReturnsTheHeading() {
        assertEquals(
            "Results · матрица · 9",
            SearchResultsLanguage.line("Results · матрица · 9", ""),
        )
    }

    @Test
    fun whitespaceLanguageReturnsTheHeading() {
        assertEquals(
            "Results · матрица · 9",
            SearchResultsLanguage.line("Results · матрица · 9", "   "),
        )
    }

    @Test
    fun englishFollowsTheHeading() {
        assertEquals(
            "Results · матрица · 9 · English",
            SearchResultsLanguage.line("Results · матрица · 9", "English"),
        )
    }
}
