package org.tvtorrentplayer.tv.rutracker

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.Collections
import kotlin.concurrent.thread

internal sealed class LoopbackRoute {
    data class Connect(val host: String, val port: Int, val officialProxy: Boolean) : LoopbackRoute()
    data object Reject : LoopbackRoute()
}

internal fun routeLoopbackRequest(headerText: String): LoopbackRoute {
    val line = headerText.lineSequence().firstOrNull()?.trim().orEmpty()
    val parts = line.split(" ")
    if (parts.size < 2) return LoopbackRoute.Reject
    return when (parts[0].uppercase()) {
        "CONNECT" -> {
            val hostPort = splitHostPort(parts[1], 443) ?: return LoopbackRoute.Reject
            LoopbackRoute.Connect(
                hostPort.first,
                hostPort.second,
                OfficialRuTrackerProxy.shouldProxyHost(hostPort.first),
            )
        }
        else -> LoopbackRoute.Reject
    }
}

internal fun splitHostPort(target: String, defaultPort: Int): Pair<String, Int>? {
    val trimmed = target.trim()
    if (trimmed.startsWith("[")) {
        val end = trimmed.indexOf(']')
        if (end < 1) return null
        val host = trimmed.substring(1, end)
        val port = trimmed.substring(end + 1).removePrefix(":").toIntOrNull() ?: defaultPort
        return host to port
    }
    if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else if (uri.scheme == "https") 443 else 80
        return host to port
    }
    val host = trimmed.substringBefore(":")
    if (host.isBlank()) return null
    val port = trimmed.substringAfter(":", defaultPort.toString()).toIntOrNull() ?: return null
    return host to port
}

internal fun readHttpHeaders(input: InputStream, limit: Int = 16_384): String {
    val buf = java.io.ByteArrayOutputStream()
    var prev = 0
    while (true) {
        val b = input.read()
        if (b < 0) break
        buf.write(b)
        if (prev == '\r'.code && b == '\n'.code) {
            val bytes = buf.toByteArray()
            if (bytes.size >= 4 &&
                bytes[bytes.size - 4] == '\r'.code.toByte() &&
                bytes[bytes.size - 3] == '\n'.code.toByte() &&
                bytes[bytes.size - 2] == '\r'.code.toByte() &&
                bytes[bytes.size - 1] == '\n'.code.toByte()
            ) {
                break
            }
        }
        prev = b
        if (buf.size() > limit) throw IOException("proxy header too large")
    }
    return buf.toString(Charsets.ISO_8859_1.name())
}

internal class OfficialProxyLoopback(
    private val openTunnel: (host: String, port: Int) -> Socket,
    private val openDirect: (host: String, port: Int) -> Socket,
) {
    private var server: ServerSocket? = null
    private val liveSockets = Collections.synchronizedList(mutableListOf<Socket>())

    fun start(): Int {
        val ss = ServerSocket()
        ss.reuseAddress = true
        ss.bind(InetSocketAddress("127.0.0.1", 0))
        server = ss
        thread(isDaemon = true, name = "official-proxy-loopback") {
            while (!ss.isClosed) {
                val client = try {
                    ss.accept()
                } catch (_: IOException) {
                    break
                }
                thread(isDaemon = true, name = "official-proxy-loopback-conn") {
                    handle(client)
                }
            }
        }
        return ss.localPort
    }

    fun stop() {
        try {
            server?.close()
        } catch (_: IOException) {
        }
        server = null
        val open = synchronized(liveSockets) { liveSockets.toList() }
        for (socket in open) {
            try {
                socket.close()
            } catch (_: IOException) {
            }
        }
    }

    private fun handle(client: Socket) {
        liveSockets.add(client)
        client.use { sock ->
            sock.soTimeout = 20_000
            val headers = try {
                readHttpHeaders(sock.getInputStream())
            } catch (_: IOException) {
                return@use
            }
            when (val route = routeLoopbackRequest(headers)) {
                LoopbackRoute.Reject -> {
                    sock.getOutputStream().write(REJECT)
                    sock.getOutputStream().flush()
                }
                is LoopbackRoute.Connect -> {
                    val upstream = try {
                        if (route.officialProxy) {
                            openTunnel(route.host, route.port)
                        } else {
                            openDirect(route.host, route.port)
                        }
                    } catch (_: Exception) {
                        sock.getOutputStream().write(BAD_GATEWAY)
                        sock.getOutputStream().flush()
                        return@use
                    }
                    upstream.use { up ->
                        val out = sock.getOutputStream()
                        out.write(ESTABLISHED)
                        out.flush()
                        sock.soTimeout = 0
                        up.soTimeout = 0
                        splice(sock, up)
                    }
                }
            }
        }
        liveSockets.remove(client)
    }

    private fun splice(client: Socket, upstream: Socket) {
        val down = thread(isDaemon = true, name = "lb-down") {
            copyQuiet(upstream.getInputStream(), client.getOutputStream(), client, upstream)
        }
        copyQuiet(client.getInputStream(), upstream.getOutputStream(), client, upstream)
        down.join()
    }

    private fun copyQuiet(from: InputStream, to: OutputStream, a: Socket, b: Socket) {
        try {
            val buf = ByteArray(16_384)
            while (true) {
                val n = from.read(buf)
                if (n < 0) break
                to.write(buf, 0, n)
                to.flush()
            }
        } catch (_: IOException) {
        } finally {
            try {
                a.close()
            } catch (_: IOException) {
            }
            try {
                b.close()
            } catch (_: IOException) {
            }
        }
    }

    private companion object {
        val ESTABLISHED = "HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(Charsets.US_ASCII)
        val REJECT = "HTTP/1.1 405 Method Not Allowed\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII)
        val BAD_GATEWAY = "HTTP/1.1 502 Bad Gateway\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII)
    }
}
