package org.tvtorrentplayer.tv.ui.newfilms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NewFilmsCacheTest {

    @Test
    fun aSavedListingOpensWithoutTheNetwork() {
        val dir = File.createTempFile("new-films", "").apply {
            delete()
            mkdirs()
        }
        val cache = NewFilmsCache(dir)
        cache.write(2026, "252", "<table><tr class='hl-tr'>film</tr></table>", 1_000L)
        val again = NewFilmsCache(dir).read(2026)
        assertEquals("252", again?.forumId)
        assertEquals(1_000L, again?.fetchedAtMs)
        assertTrue(again?.html?.contains("hl-tr") == true)
    }

    @Test
    fun aBrokenMetaIsNotAListing() {
        val dir = File.createTempFile("new-films-bad", "").apply {
            delete()
            mkdirs()
        }
        File(dir, "2026.html").writeText("<table></table>")
        File(dir, "2026.meta").writeText("not-an-id\n")
        assertNull(NewFilmsCache(dir).read(2026))
    }

    @Test
    fun aFreshListingIsNotDownloadedAgain() {
        val now = 10_000_000L
        assertFalse(NewFilmsFreshness.needsNetwork(now - 60_000L, now))
        assertTrue(NewFilmsFreshness.needsNetwork(now - NewFilmsFreshness.LISTING_MS, now))
        assertTrue(NewFilmsFreshness.needsNetwork(0L, now))
    }

    @Test
    fun columnsFollowTheContentWidth() {
        assertEquals(2, NewFilmsGrid.columns(680))
        assertEquals(3, NewFilmsGrid.columns(776))
        assertEquals(4, NewFilmsGrid.columns(1000))
        assertEquals(2, NewFilmsGrid.columns(100))
    }
}
