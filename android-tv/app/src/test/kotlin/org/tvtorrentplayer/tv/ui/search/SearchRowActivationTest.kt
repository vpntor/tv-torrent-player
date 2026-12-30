package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRowActivationTest {

    private val suggestRow = 12L
    private val statusRow = 11L

    @Test
    fun statusSentenceIsNotSentThroughSetSearchQuery() {
        assertNull(
            SearchRowActivation.suggestionQuery(
                "Идёт поиск",
                rowId = statusRow,
                suggestRowId = suggestRow,
            ),
        )
    }

    @Test
    fun suggestionRowSubmitsTheTrimmedQuery() {
        assertEquals(
            "Матрица",
            SearchRowActivation.suggestionQuery(" Матрица ", suggestRow, suggestRow),
        )
    }

    @Test
    fun blankSuggestionIsIgnored() {
        assertNull(SearchRowActivation.suggestionQuery("   ", suggestRow, suggestRow))
    }

    @Test
    fun sameSearchDoesNotWriteTheQueryBackIntoTheField() {
        assertFalse(
            SearchRowActivation.shouldWriteResultsIntoField(
                resultsQuery = "squirel",
                alreadyWrittenQuery = "squirel",
                applyingQuery = false,
            ),
        )
    }

    @Test
    fun aNewSearchWritesItsQueryIntoTheField() {
        assertTrue(
            SearchRowActivation.shouldWriteResultsIntoField(
                resultsQuery = "shrek",
                alreadyWrittenQuery = "squirel",
                applyingQuery = false,
            ),
        )
    }

    @Test
    fun resultsSkipSetSearchQueryWhileOneCallIsStillApplying() {
        assertFalse(SearchRowActivation.syncFieldFromResults(applyingQuery = true))
        assertTrue(SearchRowActivation.syncFieldFromResults(applyingQuery = false))
    }

    @Test
    fun reentrantSetSearchQueryReadsSubmitOnNullAndTheGuardSkipsIt() {
        var crashed = false
        var externalSubmit: Boolean? = null
        fun leanbackSetSearchQuery(submit: Boolean, onBarText: () -> Unit) {
            externalSubmit = submit
            onBarText()
            val flag = externalSubmit
            if (flag == null) {
                crashed = true
                return
            }
            externalSubmit = null
            if (flag) Unit
        }

        leanbackSetSearchQuery(submit = true) {
            leanbackSetSearchQuery(submit = false) {}
        }
        assertTrue(crashed)

        crashed = false
        var applying = false
        fun guarded(submit: Boolean, onBarText: () -> Unit) {
            if (applying) return
            applying = true
            try {
                leanbackSetSearchQuery(submit, onBarText)
            } finally {
                applying = false
            }
        }
        guarded(submit = true) {
            if (SearchRowActivation.syncFieldFromResults(applying)) {
                guarded(submit = false) {}
            }
        }
        assertFalse(crashed)
    }
}
