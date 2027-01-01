package org.tvtorrentplayer.tv.rutracker

import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.UnknownHostException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocket

class ProxyRoutesTest {
    private val first = InetAddress.getByName("127.0.0.2")
    private val second = InetAddress.getByName("127.0.0.1")
    private var answers = listOf(first, second)
    private val routes = OfficialRuTrackerProxy.ProxyRoutes("proxy.test", object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            assertEquals("proxy.test", hostname)
            return answers
        }
    })

    @Test fun honorsCurrentDnsAndPreservesOriginNames() {
        answers = listOf(first, second, first)
        assertEquals(listOf(first, second), routes.lookup("rutracker.org"))
        routes.connected(second)
        val ordered = routes.lookup("static.rutracker.cc")
        assertEquals(listOf(second, first), ordered)
        assertTrue(ordered.all { it.hostName == "static.rutracker.cc" })
        answers = listOf(first)
        assertEquals(listOf(first), routes.lookup("rutracker.org"))
        answers = emptyList()
        assertThrows(UnknownHostException::class.java) { routes.lookup("rutracker.org") }
    }

    @Test fun refusesOtherDestinations() {
        for (host in listOf("rutracker.org.example", "127.0.0.1", "example.org")) {
            assertThrows(UnknownHostException::class.java) { routes.lookup(host) }
        }
    }

    @Test(timeout = 15000) fun retriesAfterStalledOriginHandshakeAndRemembersOnlyWorkingRoute() {
        val certificate = HeldCertificate.Builder().addSubjectAlternativeName("proxy.test")
            .addSubjectAlternativeName("rutracker.org").build()
        val server = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val trust = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        val workers = Executors.newFixedThreadPool(2)
        try {
            server.sslContext().serverSocketFactory.createServerSocket(0, 2, first).use { stalled ->
                server.sslContext().serverSocketFactory.createServerSocket(stalled.localPort, 2, second).use { healthy ->
                    val firstAttempt = workers.submit {
                        acceptTunnel(stalled).use { socket ->

                            assertTrue(socket.inputStream.read() >= 0)
                            while (socket.inputStream.read() != -1) Unit
                        }
                    }
                    val secondAttempt = workers.submit {
                        acceptTunnel(healthy).use { outer ->
                            val inner = server.sslSocketFactory().createSocket(outer, "rutracker.org", 443, true) as SSLSocket
                            inner.use {
                                it.useClientMode = false
                                it.soTimeout = 5000
                                assertTrue(readHttpHeaders(it.inputStream).startsWith("GET /forum/ HTTP/1.1\r\n"))
                                it.outputStream.write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok".toByteArray())
                                it.outputStream.flush()
                            }
                        }
                    }
                    val factory = OfficialRuTrackerProxy.HttpsConnectSocketFactory(routes, stalled.localPort, trust.sslSocketFactory())
                    val base = OkHttpClient.Builder().sslSocketFactory(trust.sslSocketFactory(), trust.trustManager).build()
                    val client = OfficialRuTrackerProxy.tunnelClient(base, factory).newBuilder()
                        .connectTimeout(1500, TimeUnit.MILLISECONDS).callTimeout(9, TimeUnit.SECONDS).build()
                    val request = Request.Builder().url("https://rutracker.org/forum/").build()
                    client.newCall(request).execute().use { assertEquals("ok", it.body?.string()) }
                    firstAttempt.get(3, TimeUnit.SECONDS)
                    secondAttempt.get(3, TimeUnit.SECONDS)
                    assertEquals(second, routes.lookup("rutracker.org").first())
                }
            }
        } finally {
            workers.shutdownNow()
        }
    }

    private fun acceptTunnel(listener: ServerSocket): SSLSocket {
        listener.soTimeout = 8000
        val socket = listener.accept() as SSLSocket
        socket.soTimeout = 5000
        val request = readHttpHeaders(socket.inputStream)
        assertTrue(request.startsWith("CONNECT rutracker.org:443 HTTP/1.1\r\n"))
        socket.outputStream.write("HTTP/1.1 200 Connection established\r\n\r\n".toByteArray())
        socket.outputStream.flush()
        return socket
    }
}
