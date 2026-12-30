package org.tvtorrentplayer.tv.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RuTrackerSessionStoreTest {
    @Test
    fun explicitDeviceLimitIsOptionalAndSupportsCustomDurations() {
        assertEquals(Long.MAX_VALUE, RuTrackerSessionStore.localExpiry(0, 500L))
        assertEquals(500L + 97L * 86400, RuTrackerSessionStore.localExpiry(97, 500L))
    }

    @Test
    fun sessionWithoutServerLimitOutlivesThirtyDays() {
        val end = RuTrackerSessionStore.parseExpiry(listOf("bb_session=sample; Path=/"), 550)
        assertEquals(Long.MAX_VALUE, end)
        assertEquals(true, RuTrackerSession("sample", end).isValid(550L + 100L * 86400L))
    }

    @Test
    fun honorTheForumExpiryButIgnoreUnrelatedCookies() {
        assertEquals(6550L, RuTrackerSessionStore.parseExpiry(listOf(
            "bb_session=sample; Max-Age=6000", "other=sample; Max-Age=1"), 550))
        assertEquals(false, RuTrackerSession("sample", 6550L).isValid(6550))
    }

    @Test
    fun parseBbSession_picksValidCookie() {
        val headers =
            listOf(
                "bb_tracking=1; Path=/",
                "bb_session=abc123; Path=/forum/; HttpOnly; Max-Age=3600",
            )
        assertEquals("abc123", RuTrackerSessionStore.parseBbSession(headers))
    }

    @Test
    fun parseBbSession_ignoresDeleted() {
        val headers = listOf("bb_session=deleted; Max-Age=0")
        assertNull(RuTrackerSessionStore.parseBbSession(headers))
    }

    @Test
    fun sessionHeader_formatsToken() {
        val session = RuTrackerSession("tok", Long.MAX_VALUE)
        assertEquals("bb_session=tok", session.cookieHeader)
    }
}
