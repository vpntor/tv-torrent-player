package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeShelfOrderTest {

    @Test
    fun sixContinueWatchingCardsAndPopularProduceFirstThreeThenPopularThenTheRemainingThree() {
        assertEquals(
            listOf(
                HomeShelfOrder.Row.ContinueWatching(fromIndex = 0, count = 3),
                HomeShelfOrder.Row.Popular,
                HomeShelfOrder.Row.ContinueWatching(fromIndex = 3, count = 3),
            ),
            HomeShelfOrder.rows(
                continueWatchingCount = 6,
                hasPopular = true,
                hasRecent = false,
                hasStartHere = false,
            ),
        )
        assertEquals(
            listOf(
                HomeShelfOrder.Row.ContinueWatching(fromIndex = 0, count = 3),
                HomeShelfOrder.Row.Popular,
                HomeShelfOrder.Row.ContinueWatching(fromIndex = 3, count = 3),
                HomeShelfOrder.Row.RecentSearches,
            ),
            HomeShelfOrder.rows(
                continueWatchingCount = 6,
                hasPopular = true,
                hasRecent = true,
                hasStartHere = false,
            ),
        )
    }

    @Test
    fun zeroContinueWatchingCardsAndPopularProduceStartHereThenPopular() {
        assertEquals(
            listOf(
                HomeShelfOrder.Row.StartHere,
                HomeShelfOrder.Row.Popular,
            ),
            HomeShelfOrder.rows(
                continueWatchingCount = 0,
                hasPopular = true,
                hasRecent = false,
                hasStartHere = true,
            ),
        )
        assertEquals(
            listOf(
                HomeShelfOrder.Row.StartHere,
                HomeShelfOrder.Row.Popular,
                HomeShelfOrder.Row.RecentSearches,
            ),
            HomeShelfOrder.rows(
                continueWatchingCount = 0,
                hasPopular = true,
                hasRecent = true,
                hasStartHere = true,
            ),
        )
    }

    @Test
    fun popularAbsentProducesNoPopularRow() {
        assertEquals(
            listOf(
                HomeShelfOrder.Row.ContinueWatching(fromIndex = 0, count = 3),
                HomeShelfOrder.Row.ContinueWatching(fromIndex = 3, count = 3),
            ),
            HomeShelfOrder.rows(
                continueWatchingCount = 6,
                hasPopular = false,
                hasRecent = false,
                hasStartHere = false,
            ),
        )
        assertEquals(
            listOf(
                HomeShelfOrder.Row.StartHere,
                HomeShelfOrder.Row.RecentSearches,
            ),
            HomeShelfOrder.rows(
                continueWatchingCount = 0,
                hasPopular = false,
                hasRecent = true,
                hasStartHere = true,
            ),
        )
    }
}
