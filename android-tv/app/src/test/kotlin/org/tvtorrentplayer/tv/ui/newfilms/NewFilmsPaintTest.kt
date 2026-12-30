package org.tvtorrentplayer.tv.ui.newfilms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewFilmsPaintTest {

    @Test
    fun aSavedListIsShownAndNotRefreshedWhileItIsFresh() {
        val now = 10_000_000L
        val decision = NewFilmsPaint.decide(hasCards = true, fetchedAtMs = now - 60_000L, nowMs = now)
        assertEquals(NewFilmsPaint.Surface.Cards, decision.surface)
        assertFalse(decision.refreshInBackground)
    }

    @Test
    fun aStaleListStaysOnScreenWhileARefreshRuns() {
        val now = 10_000_000L
        val decision = NewFilmsPaint.decide(
            hasCards = true,
            fetchedAtMs = now - NewFilmsFreshness.LISTING_MS,
            nowMs = now,
        )
        assertEquals(NewFilmsPaint.Surface.Cards, decision.surface)
        assertTrue(decision.refreshInBackground)
    }

    @Test
    fun noSavedListShowsLoadingAndStillFetches() {
        val decision = NewFilmsPaint.decide(hasCards = false, fetchedAtMs = 0L, nowMs = 10_000_000L)
        assertEquals(NewFilmsPaint.Surface.Loading, decision.surface)
        assertTrue(decision.refreshInBackground)
    }
}
