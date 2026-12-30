package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayLaunchTest {
    @Test
    fun detailsMagnetOpensWithoutAnotherFetch() {
        assertEquals("magnet:?xt=urn:btih:abc", PlayLaunch.magnetToUse(" magnet:?xt=urn:btih:abc ", "other"))
    }

    @Test
    fun storedMagnetIsUsedWhenDetailsHasNone() {
        assertEquals("magnet:?xt=urn:btih:saved", PlayLaunch.magnetToUse("  ", "magnet:?xt=urn:btih:saved"))
        assertNull(PlayLaunch.magnetToUse(null, " "))
    }

    @Test
    fun aSecondPressKeepsTheFetchThatIsAlreadyRunning() {
        assertTrue(
            PlayLaunch.keepCurrentFetch(
                sameRelease = true,
                sameFile = true,
                fetchActive = true,
                magnetReady = false,
            ),
        )
    }

    @Test
    fun aKnownMagnetDoesNotStayOnTheOldFetch() {
        assertFalse(
            PlayLaunch.keepCurrentFetch(
                sameRelease = true,
                sameFile = true,
                fetchActive = true,
                magnetReady = true,
            ),
        )
    }

    @Test
    fun aDifferentFileDoesNotKeepTheOldFetch() {
        assertFalse(
            PlayLaunch.keepCurrentFetch(
                sameRelease = true,
                sameFile = false,
                fetchActive = true,
                magnetReady = false,
            ),
        )
    }
}
