package org.tvtorrentplayer.tv.ui.search

import java.net.Inet4Address
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.*
import org.junit.Test

class PhoneSearchServerTest {
    private val address = InetAddress.getByName("127.0.0.1") as Inet4Address
    private val port = ServerSocket(0, 1, address).use { it.localPort }
    private val origin = "http://127.0.0.1:$port"
    private val token = PhoneSearchServer.newToken()
    private val client = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build()
    private val received = CopyOnWriteArrayList<String>()

    private fun serve(key: String = token, test: () -> Unit) = runBlocking {
        val server = PhoneSearchServer(address, key, "page".toByteArray(), "js".toByteArray(), port) {
            it != "busy" && received.add(it)
        }
        try {
            server.start()
            assertEquals("$origin/#$key", server.url)
            test()
        } finally {
            server.stop()
        }
    }

    private fun post(query: String, key: String = token, from: String = origin): Int {
        val request = Request.Builder().url("$origin/search").header("Origin", from)
            .header("X-TV-Search", key).post(query.toRequestBody()).build()
        return client.newCall(request).execute().use { it.code }
    }

    @Test fun bookmarkWorksAcrossRestartsAndCanBeRevoked() {
        serve {
            assertTrue(token.matches(Regex("[A-Za-z0-9_-]{32}")))
            client.newCall(Request.Builder().url(origin).build()).execute().use {
                assertEquals("no-store", it.header("Cache-Control"))
                assertEquals("page", it.body!!.string())
            }
            assertEquals(202, post("  Мій синій трикутник  "))
            assertEquals(202, post("Тест & пример + 2020"))
        }
        serve { assertEquals(202, post("Sample title")) }
        val fresh = PhoneSearchServer.newToken()
        serve(fresh) {
            assertEquals(403, post("old"))
            assertEquals(202, post("new", fresh))
        }
        assertEquals(listOf("Мій синій трикутник", "Тест & пример + 2020", "Sample title", "new"), received)
    }

    @Test fun rejectsForeignPagesInvalidTitlesAndInactiveSearch() = serve {
        assertEquals(403, post("test", from = "https://example.org"))
        assertEquals(403, post("test", key = ""))
        assertEquals(400, post("  "))
        assertEquals(400, post("a\nb"))
        assertEquals(400, post("я".repeat(201)))
        assertEquals(400, post("a".repeat(1025)))
        assertEquals(409, post("busy"))
        assertTrue(received.isEmpty())
    }
}
