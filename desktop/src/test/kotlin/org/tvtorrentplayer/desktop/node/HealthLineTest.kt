package org.tvtorrentplayer.desktop.node

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class HealthLineTest {

    @Test
    fun showsStatusLoginAndUptimeOnly() {
        val hidden = "cookie-must-not-appear"
        val body = """
            {
              "status": "ok",
              "api_version": "1",
              "prompt_version": "v3",
              "rutracker": "ok",
              "rutracker_logged_in": true,
              "llm": "ok",
              "vpn": "up",
              "cache_records": 4,
              "uptime_s": 3661,
              "cookie": "$hidden"
            }
        """.trimIndent()
        val line = HealthLine.fromBody(body)
        assertEquals("ok · RuTracker signed in · 1h 1m", line)
        assertFalse(line!!.contains(hidden))
        assertFalse(line.contains("v3"))
        assertFalse(line.contains("cache"))
    }

    @Test
    fun signedOutUsesTheOtherLoginWord() {
        val body = """{"status":"degraded","rutracker_logged_in":false,"uptime_s":90}"""
        assertEquals("degraded · RuTracker signed out · 1m 30s", HealthLine.fromBody(body))
    }

    @Test
    fun aMissingStatusShowsNothing() {
        assertNull(HealthLine.fromBody("""{"rutracker_logged_in":true,"uptime_s":0}"""))
        assertNull(HealthLine.fromBody("not json"))
    }

    @Test
    fun theWindowReaderUsesTheSuppliedBody() {
        var calls = 0
        val line = HealthFetch.read(8765) {
            calls += 1
            """{"status":"ok","rutracker_logged_in":true,"uptime_s":12,"cookie":"cookie-must-not-appear"}"""
        }
        assertEquals(1, calls)
        assertEquals("ok · RuTracker signed in · 12s", line)
        assertFalse(line!!.contains("cookie-must-not-appear"))
    }

    @Test
    fun aPortOutsideRangeDoesNotRead() {
        var calls = 0
        assertNull(HealthFetch.read(0) { calls += 1; "{}" })
        assertEquals(0, calls)
    }

    @Test
    fun aShortUptimeIsSeconds() {
        assertEquals("0s", HealthLine.uptime(0))
        assertEquals("0s", HealthLine.uptime(-4))
        assertEquals("12s", HealthLine.uptime(12))
    }
}
