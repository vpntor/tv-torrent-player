package org.tvtorrentplayer.desktop.settings

import kotlinx.serialization.Serializable

@Serializable
data class NodeDesktopSettings(
    val port: Int = 8765,
    val bindHost: String = "127.0.0.1",
    val startNodeOnLaunch: Boolean = false,
    val startOnLogin: Boolean = false,
    val closeToTray: Boolean = true,
    val startMinimized: Boolean = false,
)

fun updatePort(current: NodeDesktopSettings, text: String): NodeDesktopSettings {
    val port = text.trim().toIntOrNull() ?: return current
    if (!isUserPort(port)) return current
    return current.copy(port = port)
}

fun isUserPort(port: Int): Boolean = port in 1024..65535 && port != NORMALIZER_PORT

const val NORMALIZER_PORT = 8766
