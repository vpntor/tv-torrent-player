package org.tvtorrentplayer.tv.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TopicProbeTest {

    @Test
    fun topicUrlIsFixed() {
        assertEquals("https://rutracker.org/forum/viewtopic.php?t=6489937", topicUrl())
    }

    @Test
    fun status200WithoutMarkersIsFalse() {
        assertFalse(looksLikeChallenge(200, "<html><title>Topic</title></html>"))
    }

    @Test
    fun markerJustAMomentAt200() {
        assertTrue(looksLikeChallenge(200, "<html><title>just a moment</title></html>"))
    }

    @Test
    fun markerCfChlAt200() {
        assertTrue(looksLikeChallenge(200, "prefix cf-chl suffix"))
    }

    @Test
    fun markerChallengePlatformAt200() {
        assertTrue(looksLikeChallenge(200, "challenge-platform"))
    }

    @Test
    fun titleMixedCaseIsTrue() {
        assertTrue(looksLikeChallenge(200, "<Title>Just A Moment"))
    }

    @Test
    fun status403EmptyIsTrue() {
        assertTrue(looksLikeChallenge(403, ""))
    }

    @Test
    fun status403With499AIsTrue() {
        assertTrue(looksLikeChallenge(403, "a".repeat(499)))
    }

    @Test
    fun status403With500AIsFalse() {
        assertFalse(looksLikeChallenge(403, "a".repeat(500)))
    }

    @Test
    fun status403With600SpacesIsTrue() {
        assertTrue(looksLikeChallenge(403, " ".repeat(600)))
    }

    @Test
    fun status0EmptyIsFalse() {
        assertFalse(looksLikeChallenge(0, ""))
    }
}
