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
import org.tvtorrentplayer.tv.download.PhoneDownloadStatus
import org.tvtorrentplayer.tv.download.PhoneTorrentLink
import org.junit.Assert.*
import org.junit.Test

class PhoneSearchServerTest {
    private val address = InetAddress.getByName("127.0.0.1") as Inet4Address
    private val port = ServerSocket(0, 1, address).use { it.localPort }
    private val origin = "http://127.0.0.1:$port"
    private val token = PhoneSearchServer.newToken()
    private val client = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build()
    private val received = CopyOnWriteArrayList<String>()
    private val downloads = CopyOnWriteArrayList<PhoneTorrentLink>()

    private fun serve(key: String = token, test: () -> Unit) = runBlocking {
        val server = PhoneSearchServer(
            address, key, "page".toByteArray(), "js".toByteArray(), port,
            download = { link -> if (downloads.isEmpty() && downloads.add(link)) "ticket" else null },
            status = { if (it == "ticket") PhoneDownloadStatus.ADDED else null },
        ) {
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

    private fun send(path: String, query: String, key: String = token, from: String = origin) =
        client.newCall(Request.Builder().url("$origin/$path").header("Origin", from)
            .header("X-TV-Search", key).post(query.toRequestBody()).build()).execute()

    private fun post(query: String, key: String = token, from: String = origin): Int =
        send("search", query, key, from).use { it.code }

    @Test fun longMagnetAndItsReceiptAreSeparateFromSearch() = serve {
        val magnet = "magnet:?xt=urn:btih:" + "a".repeat(40) + "&tr=udp%3A%2F%2Fexample.org".repeat(80)
        send("download", magnet).use {
            assertEquals(202, it.code)
            assertEquals("ticket", it.body!!.string())
            assertEquals("no-store", it.header("Cache-Control"))
        }
        assertEquals(magnet, (downloads.single() as PhoneTorrentLink.Magnet).uri)
        send("download/status", "ticket").use {
            assertEquals(200, it.code)
            assertEquals("ADDED", it.body!!.string())
        }
        send("download/status", "other").use { assertEquals(404, it.code) }
        send("download", magnet).use { assertEquals(409, it.code) }
        assertTrue(received.isEmpty())
    }

    @Test fun rejectsInvalidOrUnpairedDownloadCommands() = serve {
        val url = "https://example.org/film.torrent"
        for ((route, body) in listOf("download" to url, "download/status" to "ticket")) {
            send(route, body, "bad").use { assertEquals(403, it.code) }
            send(route, body, from = "https://example.org").use { assertEquals(403, it.code) }
        }
        for (input in listOf("a title", "magnet:?xt=broken", "$url\nbad", url + "x".repeat(32768))) {
            send("download", input).use { assertEquals(400, it.code) }
        }
        assertTrue(downloads.isEmpty())
        assertEquals(400, post(url))
        assertEquals(400, post("MaGnEt:?xt=urn:btih:" + "f".repeat(40)))
        assertTrue(received.isEmpty())
        send("download", url).use { assertEquals(202, it.code) }
        assertTrue(downloads.single() is PhoneTorrentLink.Direct)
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
