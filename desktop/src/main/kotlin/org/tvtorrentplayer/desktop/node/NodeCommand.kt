package org.tvtorrentplayer.desktop.node

import org.tvtorrentplayer.desktop.settings.isUserPort

object NodeCommand {
    fun line(java: String, jar: String, port: Int): List<String> {
        val runtime = java.trim()
        val archive = jar.trim()
        if (runtime.isEmpty() || archive.isEmpty() || !isUserPort(port)) return emptyList()
        val command = listOf(runtime, "-jar", archive, "--port", port.toString())
        return if (allowed(command)) command else emptyList()
    }

    fun allowed(command: List<String>): Boolean = command.none { token ->
        token.substringAfterLast('/').substringAfterLast('\\').equals("ctl.sh", ignoreCase = true)
    }
}
