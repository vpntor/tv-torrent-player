package org.tvtorrentplayer.tv.data.bookmarks

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookmarkRiskyTest {

    @Test
    fun belowTheFloorIsRisky() {
        assertTrue(BookmarkIds.isRisky(seeders = 49, minSeeders = 50))
    }

    @Test
    fun equalToTheFloorIsNot() {
        assertFalse(BookmarkIds.isRisky(seeders = 50, minSeeders = 50))
    }

    @Test
    fun aFloorOfZeroIsNotRisky() {
        assertFalse(BookmarkIds.isRisky(seeders = 0, minSeeders = 0))
        assertFalse(BookmarkIds.isRisky(seeders = -1, minSeeders = 0))
    }
}
