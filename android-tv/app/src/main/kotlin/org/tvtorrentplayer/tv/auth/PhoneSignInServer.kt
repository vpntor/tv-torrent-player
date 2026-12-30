package org.tvtorrentplayer.tv.auth

import java.io.BufferedInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
class PhoneInput(val username: String, val password: String, val captcha: String = "")

class PhoneSignInServer(
    private val page: ByteArray,
    private val script: ByteArray,
    private val lifetimeMs: Long = 180_000,
    private val received: (PhoneInput) -> Unit,
) : AutoCloseable {
    private val random = SecureRandom()
    private val key = ByteArray(32).also(random::nextBytes)
    private val route = "/" + encode(ByteArray(18).also(random::nextBytes))
    private val closed = AtomicBoolean()
    private val used = AtomicBoolean()
    private val listener = ServerSocket()
    private var origin = ""
    private var deadline = 0L
    @Volatile private var peer: Socket? = null

    fun open(address: InetAddress): String {
        require(address.isSiteLocalAddress || address.isLoopbackAddress)
        listener.bind(java.net.InetSocketAddress(address, 0), 4)
        listener.soTimeout = 800
        origin = "http://${address.hostAddress}:${listener.localPort}"
        deadline = System.nanoTime() + lifetimeMs * 1_000_000
        thread(name = "tv-signin", isDaemon = true) {
            try {
                while (active()) {
                    try {
                        listener.accept().use { socket ->
                            peer = socket
                            socket.soTimeout = 2500
                            if (active()) respond(socket)
                        }
                    } catch (_: Exception) {

                    } finally {
                        peer = null
                    }
                }
            } finally {
                close()
            }
        }
        return "$origin$route#${encode(key)}"
    }

    private fun active() = !closed.get() && !used.get() && System.nanoTime() < deadline

    private fun respond(socket: Socket) {
        val input = BufferedInputStream(socket.getInputStream())
        var remaining = 8192
        fun line(): String {
            val s = StringBuilder()
            while (remaining-- > 0) {
                val c = input.read()
                require(c >= 0)
                if (c == 10) return s.toString().trimEnd('\r')
                s.append(c.toChar())
            }
            error("Header too large")
        }
        val request = line().split(' ')
        val headers = mutableMapOf<String, String>()
        while (true) {
            val field = line()
            if (field.isEmpty()) break
            val k = field.substringBefore(':').lowercase()
            require(k !in headers)
            headers[k] = field.substringAfter(':').trim()
        }
        fun reply(status: String, type: String = "text/plain", bytes: ByteArray = byteArrayOf()) {
            val head = listOf(
                "HTTP/1.1 $status", "Content-Type: $type; charset=utf-8", "Content-Length: ${bytes.size}",
                "Cache-Control: no-store", "Connection: close", "Referrer-Policy: no-referrer",
                "X-Content-Type-Options: nosniff", "X-Frame-Options: DENY",
                "Content-Security-Policy: default-src 'none'; img-src data:; script-src 'self'; style-src 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'; form-action 'none'; base-uri 'none'",
            ).joinToString("\r\n") + "\r\n\r\n"
            socket.getOutputStream().apply { write(head.toByteArray()); write(bytes); flush() }
        }
        if (!active() || headers["host"] != origin.removePrefix("http://") || request.size != 3) {
            return reply("403 Forbidden")
        }
        val target = request[1]
        if (request[0] == "GET" && target == route) return reply("200 OK", "text/html", page.decodeToString().replace("@script", "$route.js").toByteArray())
        if (request[0] == "GET" && target == "$route.js") return reply("200 OK", "application/javascript", script)
        if (request[0] != "POST" || target != route || headers["origin"] != origin ||
            headers["content-type"] != "application/octet-stream" || "transfer-encoding" in headers) {
            return reply("403 Forbidden")
        }
        val n = headers["content-length"]?.toIntOrNull() ?: 0
        if (n !in 29..4096) return reply("400 Bad Request")
        val body = ByteArray(n)
        java.io.DataInputStream(input).readFully(body)
        val data = runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, body, 0, 12))
            val clear = cipher.doFinal(body, 12, n - 12)
            try {
                Json.decodeFromString(PhoneInput.serializer(), clear.decodeToString())
            } finally {
                clear.fill(0)
            }
        }.getOrNull() ?: return reply("400 Bad Request")
        if (data.username.isBlank() || data.password.isEmpty() || !active() || !used.compareAndSet(false, true)) {
            return reply("410 Gone")
        }
        try {
            reply("202 Accepted")
        } finally {
            if (!closed.get()) received(data)
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { listener.close() }
        runCatching { peer?.close() }
        key.fill(0)
    }

    private fun encode(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
