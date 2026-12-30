package org.tvtorrentplayer.tv.data

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentSearchesRepositoryTest {

    @Test
    fun withoutQueriesDropsEveryStoredQuery() {
        assertEquals(
            emptyList<String>(),
            RecentSearchesRepository.withoutQueries(listOf("Alpha", "Beta")),
        )
        assertEquals(emptyList<String>(), RecentSearchesRepository.withoutQueries(emptyList()))
    }

    @Test
    fun addOrderKeepsNewestFirstAndDropsCaseDuplicates() {
        val afterTwo = RecentSearchesRepository.queriesAfterAdd(
            RecentSearchesRepository.queriesAfterAdd(emptyList(), "Alpha"),
            "Beta",
        )
        assertEquals(listOf("Beta", "Alpha"), afterTwo)
        assertEquals(
            listOf("alpha", "Beta"),
            RecentSearchesRepository.queriesAfterAdd(afterTwo, " alpha "),
        )
    }

    @Test
    fun blankQueryDoesNotChangeOrder() {
        val existing = listOf("Beta", "Alpha")
        assertEquals(existing, RecentSearchesRepository.queriesAfterAdd(existing, "  "))
    }

    @Test
    fun addOrderStopsAtTwenty() {
        val existing = (1..20).map { "q$it" }
        val next = RecentSearchesRepository.queriesAfterAdd(existing, "newest")
        assertEquals(20, next.size)
        assertEquals("newest", next.first())
        assertEquals("q19", next.last())
    }
}
