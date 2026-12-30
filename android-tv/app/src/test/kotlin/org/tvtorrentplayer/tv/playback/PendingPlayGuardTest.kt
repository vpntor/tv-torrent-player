package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingPlayGuardTest {

    @Test
    fun cancelRetiresTheFilmThatWasWaiting() {
        val guard = PendingPlayGuard()
        val waiting = guard.begin()
        guard.cancel()
        assertFalse(guard.isCurrent(waiting))
        assertNull(guard.continueAfterAuth())
    }

    @Test
    fun aNewPlayDropsThePreviousFilm() {
        val guard = PendingPlayGuard()
        val first = guard.begin()
        val second = guard.begin()
        assertFalse(guard.isCurrent(first))
        assertTrue(guard.isCurrent(second))
        assertNull(guard.continueAfterAuth())
    }

    @Test
    fun cancelledSignInDoesNotContinueTheFilm() {
        val guard = PendingPlayGuard()
        val waiting = guard.begin()
        assertTrue(guard.armAuth(waiting))
        guard.cancel()
        assertNull(guard.continueAfterAuth())
        assertFalse(guard.isCurrent(waiting))
    }

    @Test
    fun authContinueIsOnlyForTheArmedFilm() {
        val guard = PendingPlayGuard()
        val waiting = guard.begin()
        assertTrue(guard.armAuth(waiting))
        val continued = guard.continueAfterAuth()
        assertTrue(continued != null && guard.isCurrent(continued))
        assertFalse(guard.isCurrent(waiting))
        assertNull(guard.continueAfterAuth())
    }

    @Test
    fun aNewPlayAfterAuthWasArmedDoesNotContinueTheOldFilm() {
        val guard = PendingPlayGuard()
        val first = guard.begin()
        assertTrue(guard.armAuth(first))
        val second = guard.begin()
        assertNull(guard.continueAfterAuth())
        assertTrue(guard.isCurrent(second))
        assertFalse(guard.armAuth(first))
    }
}
