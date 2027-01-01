package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchResultPositionTest {
    private val selected = SearchResultPosition("c", 2)

    @Test
    fun returnsToTheSameCardAfterReordering() {
        val ids = listOf("c", "b", "a")
        assertEquals(0, selected.resolve(ids.size, ids::get))
    }

    @Test
    fun keepsTheSameIndexWhenTheCardIsUnchanged() {
        val ids = listOf("a", "b", "c", "d")
        assertEquals(2, selected.resolve(ids.size, ids::get))
    }

    @Test
    fun choosesNearestRemainingCardWhenFilteredOut() {
        val ids = listOf("a", "b")
        assertEquals(1, selected.resolve(ids.size, ids::get))
    }

    @Test
    fun emptyResultsHaveNoFocusTarget() {
        assertNull(selected.resolve(0) { error("No cards") })
    }
}
