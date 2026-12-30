package org.tvtorrentplayer.tv.rutracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

class OfficialProxyLoopbackTest {

    @Test
    fun connectAllowlistedHostUsesOfficialTunnel() {
        assertRouted(
            request = "CONNECT rutracker.org:443 HTTP/1.1\r\nHost: rutracker.org:443\r\n\r\n",
            expectTunnel = true,
            expectHost = "rutracker.org",
        )
    }

    @Test
    fun connectOtherHostUsesDirect() {
        assertRouted(
            request = "CONNECT example.com:443 HTTP/1.1\r\nHost: example.com:443\r\n\r\n",
            expectTunnel = false,
            expectHost = "example.com",
        )
    }

    @Test
    fun relativeGetIsRejected() {
        val lb = OfficialProxyLoopback(
            openTunnel = { _, _ -> error("tunnel") },
            openDirect = { _, _ -> error("direct") },
        )
        val port = lb.start()
        try {
            val client = Socket("127.0.0.1", port)
            client.soTimeout = 5_000
            client.getOutputStream().write("GET / HTTP/1.1\r\nHost: rutracker.org\r\n\r\n".toByteArray())
            client.getOutputStream().flush()
            val headers = readHttpHeaders(client.getInputStream())
            assertTrue(headers.startsWith("HTTP/1.1 405"))
            client.close()
        } finally {
            lb.stop()
        }
    }

    @Test
    fun routeParserMarksOfficialHost() {
        val route = routeLoopbackRequest("CONNECT static.rutracker.cc:443 HTTP/1.1\r\n\r\n")
        assertTrue(route is LoopbackRoute.Connect)
        val connect = route as LoopbackRoute.Connect
        assertEquals("static.rutracker.cc", connect.host)
        assertEquals(443, connect.port)
        assertTrue(connect.officialProxy)
    }

    private fun assertRouted(request: String, expectTunnel: Boolean, expectHost: String) {
        val upstream = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        var tunnelHost = ""
        var directHost = ""
        val lb = OfficialProxyLoopback(
            openTunnel = { host, _ ->
                tunnelHost = host
                Socket("127.0.0.1", upstream.localPort)
            },
            openDirect = { host, _ ->
                directHost = host
                Socket("127.0.0.1", upstream.localPort)
            },
        )
        val port = lb.start()
        try {
            val clientJob = thread {
                val client = Socket("127.0.0.1", port)
                client.soTimeout = 5_000
                val out = client.getOutputStream()
                out.write(request.toByteArray(Charsets.US_ASCII))
                out.flush()
                val headers = readHttpHeaders(client.getInputStream())
                assertTrue(headers.startsWith("HTTP/1.1 200"))
                out.write("ping".toByteArray(Charsets.US_ASCII))
                out.flush()
                client.close()
            }
            val origin = upstream.accept()
            origin.soTimeout = 5_000
            val buf = ByteArray(4)
            var n = 0
            while (n < 4) {
                val read = origin.getInputStream().read(buf, n, 4 - n)
                if (read < 0) break
                n += read
            }
            assertEquals("ping", String(buf, 0, n, Charsets.US_ASCII))
            clientJob.join(5_000)
            if (expectTunnel) {
                assertEquals(expectHost, tunnelHost)
                assertEquals("", directHost)
            } else {
                assertEquals(expectHost, directHost)
                assertEquals("", tunnelHost)
            }
            origin.close()
        } finally {
            lb.stop()
            upstream.close()
        }
    }
}
