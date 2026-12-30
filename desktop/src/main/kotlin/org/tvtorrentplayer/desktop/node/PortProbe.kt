package org.tvtorrentplayer.desktop.node

import java.net.InetSocketAddress
import java.net.Socket

object PortProbe {

    fun taken(port: Int, connect: (Int) -> Boolean = ::connectLocalhost): Boolean {
        if (port !in 1..65535) return false
        return connect(port)
    }

    private fun connectLocalhost(port: Int): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress("127.0.0.1", port), 200)
                true
            }
        } catch (_: Exception) {
            false
        }
    }
}
