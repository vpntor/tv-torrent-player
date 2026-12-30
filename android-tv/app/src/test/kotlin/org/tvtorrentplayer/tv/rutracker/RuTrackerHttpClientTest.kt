package org.tvtorrentplayer.tv.rutracker

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuTrackerHttpClientTest {

    @Test
    fun fetchSearchHtml_usesTrackerPhpWithWhitelist() {
        val server = MockWebServer()
        server.start()
        try {
            val client =
                RuTrackerHttpClient(
                    baseUrl = server.url("/forum/").toString(),
                    client = OkHttpClient(),
                )
            server.enqueue(MockResponse().setBody("<html>ok</html>"))
            val html = client.fetchSearchHtml("matrix")
            val recorded = server.takeRequest()
            assertEquals("GET", recorded.method)
            assertTrue(recorded.path!!.contains("tracker.php"))
            assertTrue(recorded.path!!.contains("nm=matrix"))
            assertTrue(recorded.path!!.contains("f="))
            assertTrue(recorded.path!!.contains("313"))
            assertTrue(recorded.path!!.contains("o=10"))
            assertEquals("<html>ok</html>", html)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun fetchTopicAndMagnet_usesViewtopicPhp() {
        val server = MockWebServer()
        server.start()
        try {
            val magnetHtml =
                """
                <a id="topic-title" href="viewtopic.php?t=42">T</a>
                <a class="magnet-link" href="magnet:?xt=urn:btih:DEADBEEF">m</a>
                """
                    .trimIndent()
            server.enqueue(MockResponse().setBody(magnetHtml))
            val client =
                RuTrackerHttpClient(
                    baseUrl = server.url("/forum/").toString(),
                    headersProvider = RuTrackerHeadersProvider {
                        RuTrackerRequestHeaders(cookie = "bb_data=sample", userAgent = "TestAgent/1")
                    },
                    client = OkHttpClient(),
                )
            val magnet = client.fetchMagnet("42")
            val recorded = server.takeRequest()
            assertTrue(recorded.path!!.contains("viewtopic.php"))
            assertTrue(recorded.path!!.contains("t=42"))
            assertEquals("TestAgent/1", recorded.getHeader("User-Agent"))
            assertEquals("bb_data=sample", recorded.getHeader("Cookie"))
            assertNotNull(magnet)
            assertEquals("42", magnet!!.topicId)
            assertTrue(magnet.magnetUri.startsWith("magnet:"))
        } finally {
            server.shutdown()
        }
    }
}
