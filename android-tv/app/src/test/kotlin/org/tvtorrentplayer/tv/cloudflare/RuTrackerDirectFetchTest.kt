package org.tvtorrentplayer.tv.cloudflare

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tvtorrentplayer.tv.rutracker.RuTrackerHttpClient
import org.tvtorrentplayer.tv.rutracker.RuTrackerHttpFetch

class RuTrackerDirectFetchTest {

    private val fetch = RuTrackerDirectFetch(RuTrackerHttpClient(baseUrl = "http://127.0.0.1:1"))

    @Test
    fun http200ChallengeNeedsClearance() {
        val body = "<html><head><title>Just a moment...</title></head><body>cf-chl-bypass</body></html>"
        val result = fetch.classify(RuTrackerHttpFetch(200, body), clearedOnce = false)
        assertTrue(result is RuTrackerDirectFetchResult.NeedClearance)
    }

    @Test
    fun http200ChallengeAfterRetryIsBody() {
        val body = "<html><title>Just a moment...</title>challenge-platform</html>"
        val result = fetch.classify(RuTrackerHttpFetch(200, body), clearedOnce = true)
        assertTrue(result is RuTrackerDirectFetchResult.Ok)
    }

    @Test
    fun http200SearchTableIsOk() {
        val body = "<table><tr class=\"hl-tr\"><td>Inception</td></tr></table>"
        val result = fetch.classify(RuTrackerHttpFetch(200, body), clearedOnce = false)
        assertTrue(result is RuTrackerDirectFetchResult.Ok)
    }

    @Test
    fun http200LoginFormNeedsSignIn() {
        val body = "<form id=\"login-form\"><input name=\"login_username\"></form>"
        val result = fetch.classify(RuTrackerHttpFetch(200, body), clearedOnce = false)
        assertTrue(result is RuTrackerDirectFetchResult.NeedSignIn)
    }

    @Test
    fun emptyHtmlChallengeIsClearance() {
        val body = "<html><title>Just a moment...</title><script>challenge-platform</script></html>"
        assertEquals(EmptySearchHtml.Clearance, classifyEmptySearchHtml(body))
    }

    @Test
    fun emptyHtmlWithRowsMarkerIsNothingFound() {
        assertEquals(EmptySearchHtml.NothingFound, classifyEmptySearchHtml("<tr class=\"hl-tr\"></tr>"))
    }

    @Test
    fun emptySearchTableIsNothingFound() {
        val body = "<table id=\"tor-tbl\"><tr><td> Не найдено</td></tr></table>" + "x".repeat(600)
        assertEquals(EmptySearchHtml.NothingFound, classifyEmptySearchHtml(body))
    }

    @Test
    fun emptyHtmlLoginIsAuth() {
        val body = "<html><input name=\"login_username\"></form>" + "x".repeat(600)
        assertEquals(EmptySearchHtml.Auth, classifyEmptySearchHtml(body))
    }
}
