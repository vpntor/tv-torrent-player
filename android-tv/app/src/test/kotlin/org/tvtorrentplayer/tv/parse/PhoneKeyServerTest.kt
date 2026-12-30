package org.tvtorrentplayer.tv.parse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket

class PhoneKeyServerTest {
    private val key = "AQ.abcdefghijklmnopqrstuvwxyz0123456789"

    @Test
    fun theHomeAddressSkipsTheTunnel() {
        val chosen = LanAddress.choose(
            listOf(
                LanNic("tun0", "10.8.0.2"),
                LanNic("eth0", "192.0.2.20"),
                LanNic("lo", "127.0.0.1"),
            ),
        )
        assertEquals("192.0.2.20", chosen)
    }

    @Test
    fun aPageWithoutTheCodeShowsNothingToPaste() {
        val server = PhoneKeyServer(pin = "123456", nowMs = { 1_000L })
        val denied = server.reply("GET", "/", "")
        assertEquals(403, denied.status)
        assertFalse(denied.body.contains("123456"))
        assertFalse(denied.body.contains("name=\"key\""))
    }

    @Test
    fun theRightCodeSavesOnceAndThePageDoesNotRepeatTheKey() {
        var now = 5_000L
        val server = PhoneKeyServer(pin = "123456", nowMs = { now })
        val form = server.reply("GET", "/?pin=123456", "")
        assertEquals(200, form.status)
        assertTrue(form.body.contains("name=\"key\""))
        val saved = server.reply("POST", "/", "pin=123456&key=$key")
        assertEquals(200, saved.status)
        assertFalse(saved.body.contains(key))
        assertEquals(key, server.acceptedKey)
        val again = server.reply("POST", "/", "pin=123456&key=$key")
        assertEquals(410, again.status)
        var later = 5_000L
        val fresh = PhoneKeyServer(pin = "123456", nowMs = { later })
        later += PhoneKeyServer.LIFETIME_MS
        assertTrue(fresh.expired())
    }

    @Test
    fun aWrongCodeDoesNotSave() {
        val server = PhoneKeyServer(pin = "123456", nowMs = { 1_000L })
        val denied = server.reply("POST", "/", "pin=000000&key=$key")
        assertEquals(403, denied.status)
        assertNull(server.acceptedKey)
        assertFalse(denied.body.contains(key))
    }

    @Test
    fun theOpenPageAnswersOnTheChosenAddress() {
        val server = PhoneKeyServer(pin = "654321", nowMs = { System.currentTimeMillis() })
        val port = server.open("127.0.0.1")
        try {
            val denied = http("127.0.0.1", port, "GET / HTTP/1.1\r\nHost: localhost\r\n\r\n")
            assertTrue(denied.startsWith("HTTP/1.1 403"))
            val allowed = http(
                "127.0.0.1",
                port,
                "GET /?pin=654321 HTTP/1.1\r\nHost: localhost\r\n\r\n",
            )
            assertTrue(allowed.startsWith("HTTP/1.1 200"))
            assertTrue(allowed.contains("name=\"key\""))
        } finally {
            server.close()
        }
    }

    private fun http(host: String, port: Int, request: String): String {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), 2000)
            socket.soTimeout = 2000
            socket.getOutputStream().write(request.toByteArray())
            return BufferedReader(InputStreamReader(socket.getInputStream())).readText()
        }
    }
}
