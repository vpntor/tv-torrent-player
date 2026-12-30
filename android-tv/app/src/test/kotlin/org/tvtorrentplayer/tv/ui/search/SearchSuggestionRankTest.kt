package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchSuggestionRankTest {

    @Test
    fun emptyQueryReturnsRecentsAndDoesNotInvent() {
        assertEquals(
            listOf("матрица", "как"),
            SearchSuggestionRank.rank("", listOf("матрица", "как")),
        )
        assertEquals(
            listOf("матрица", "как"),
            SearchSuggestionRank.rank("   ", listOf("матрица", "как")),
        )
        assertEquals(emptyList<String>(), SearchSuggestionRank.rank("", emptyList()))
        assertEquals(
            emptyList<String>(),
            SearchSuggestionRank.rank("нет такого", listOf("матрица", "как")),
        )
    }

    @Test
    fun prefixMatchKeepsRecentOrder() {
        assertEquals(
            listOf("alpine", "alpha"),
            SearchSuggestionRank.rank("al", listOf("alpine", "matrix", "alpha")),
        )
        assertEquals(
            listOf("матрица 1999", "матрица"),
            SearchSuggestionRank.rank("мат", listOf("матрица 1999", "matrix", "матрица")),
        )
    }

    @Test
    fun prefixIsCaseInsensitiveInEnglishAndRussian() {
        assertEquals(listOf("Matrix"), SearchSuggestionRank.rank("mat", listOf("Matrix")))
        assertEquals(listOf("матрица"), SearchSuggestionRank.rank("МАТ", listOf("матрица")))
        assertEquals(listOf("Ёлки"), SearchSuggestionRank.rank("ёл", listOf("Ёлки")))
    }

    @Test
    fun exactQueryIsNotOfferedAgain() {
        assertEquals(emptyList<String>(), SearchSuggestionRank.rank("матрица", listOf("Матрица")))
        assertEquals(
            listOf("матрица 1999"),
            SearchSuggestionRank.rank("матрица", listOf("Матрица", "матрица 1999")),
        )
    }

    @Test
    fun trailingSpaceKeepsLongerStoredQueries() {
        assertEquals(
            listOf("матрица 1999"),
            SearchSuggestionRank.rank("матрица ", listOf("матрица", "матрица 1999")),
        )
    }

    @Test
    fun currentTokenCompletesFromRecentWordsAfterStoredQueries() {
        val recent = listOf("matrix", "как приручить дракона")
        assertEquals(
            listOf("matrix", "the matrix"),
            SearchSuggestionRank.rank("the mat", recent),
        )
        assertEquals(
            listOf("как приручить дракона", "приручить"),
            SearchSuggestionRank.rank("пр", recent),
        )
    }

    @Test
    fun tokenCompletionUsesAWordFromALongerStoredQuery() {
        assertEquals(
            listOf("матрица 1999", "матрица"),
            SearchSuggestionRank.rank("мат", listOf("матрица 1999")),
        )
    }

    @Test
    fun blankAndCaseDuplicatesDoNotCreateExtraSuggestions() {
        assertEquals(
            listOf("Матрица"),
            SearchSuggestionRank.rank("", listOf("Матрица", " ", "матрица")),
        )
    }

    @Test
    fun rankStopsAtTheLimitInRecentOrder() {
        val recent = (1..10).map { "q$it" }
        assertEquals(listOf("q1", "q2", "q3"), SearchSuggestionRank.rank("", recent, limit = 3))
        assertEquals(listOf("q1", "q2"), SearchSuggestionRank.rank("q", recent, limit = 2))
    }
}
