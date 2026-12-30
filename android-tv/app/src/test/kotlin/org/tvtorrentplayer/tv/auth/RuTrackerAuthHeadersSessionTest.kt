package org.tvtorrentplayer.tv.auth

import org.junit.Assert.assertEquals
import org.junit.Test
import org.tvtorrentplayer.tv.cloudflare.CfClearance

class RuTrackerAuthHeadersSessionTest {

    @Test
    fun mergedHeadersIncludeSessionAndClearance() {
        val session = RuTrackerSession("tok", Long.MAX_VALUE)
        val clearance = CfClearance("cf", "Mozilla/Tv", Long.MAX_VALUE)
        val headers = RuTrackerAuthHeadersProvider.headersFor(session, clearance)
        assertEquals("bb_session=tok; cf_clearance=cf", headers.cookie)
        assertEquals("Mozilla/Tv", headers.userAgent)
    }

    @Test
    fun blankClearanceUserAgentFallsBackToDefault() {
        val session = RuTrackerSession("tok", Long.MAX_VALUE)
        val clearance = CfClearance("cf", "", Long.MAX_VALUE)
        val headers = RuTrackerAuthHeadersProvider.headersFor(session, clearance)
        assertEquals("bb_session=tok", headers.cookie)
        assertEquals(RuTrackerAuthHeadersProvider.DEFAULT_USER_AGENT, headers.userAgent)
    }

    @Test
    fun missingClearanceStillSendsDefaultUserAgent() {
        val headers = RuTrackerAuthHeadersProvider.headersFor(null, null)
        assertEquals("", headers.cookie)
        assertEquals(RuTrackerAuthHeadersProvider.DEFAULT_USER_AGENT, headers.userAgent)
    }
}
