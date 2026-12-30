package org.tvtorrentplayer.tv.vpn

import java.util.concurrent.CopyOnWriteArrayList

object TorrentBindGate {
    @Volatile
    var tunnelUp: Boolean = false
        private set

    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun setTunnelUp(up: Boolean) {
        if (tunnelUp == up) return
        tunnelUp = up
        for (listener in listeners) {
            try {
                listener.invoke()
            } catch (_: Exception) {
            }
        }
    }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }
}
