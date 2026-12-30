package org.tvtorrentplayer.tv.cloudflare

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tvtorrentplayer.tv.rutracker.RuTrackerHttpClient
import org.tvtorrentplayer.tv.rutracker.RuTrackerRequestHeaders
import org.tvtorrentplayer.tv.rutracker.RuTrackerHeadersProvider

class RuTrackerClearanceFetchTest {

    @Test
    fun fetch403_requestsClearanceOnce() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(403).setBody(""))
            server.enqueue(MockResponse().setResponseCode(403).setBody(""))
            val client =
                RuTrackerHttpClient(
                    baseUrl = server.url("/forum/").toString(),
                    headersProvider = RuTrackerHeadersProvider {
                        RuTrackerRequestHeaders(
                            cookie = "cf_clearance=stale",
                            userAgent = "TvTest/1",
                        )
                    },
                    client = OkHttpClient(),
                )
            val direct = RuTrackerDirectFetch(client)
            val first = direct.fetchSearchHtml("matrix", clearedOnce = false)
            assertTrue(first is RuTrackerDirectFetchResult.NeedClearance)
            val second = direct.fetchSearchHtml("matrix", clearedOnce = true)
            assertTrue(second is RuTrackerDirectFetchResult.HttpError)
            assertEquals(403, (second as RuTrackerDirectFetchResult.HttpError).status)
        } finally {
            server.shutdown()
        }
    }
}
