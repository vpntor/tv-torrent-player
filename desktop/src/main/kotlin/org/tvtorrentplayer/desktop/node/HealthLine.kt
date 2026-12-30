package org.tvtorrentplayer.desktop.node

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.tvtorrentplayer.desktop.DesktopCopy
import org.tvtorrentplayer.desktop.DesktopText
import java.net.HttpURLConnection
import java.net.URI

object HealthLine {
    private val json = Json { ignoreUnknownKeys = true }

    fun fromBody(body: String, copy: DesktopCopy = DesktopText.english): String? {
        val fields = try {
            json.decodeFromString<Shown>(body)
        } catch (_: Exception) {
            return null
        }
        if (fields.status.isBlank()) return null
        return format(fields.status, fields.rutracker_logged_in, fields.uptime_s, copy)
    }

    fun format(
        status: String,
        loggedIn: Boolean,
        uptimeSeconds: Long,
        copy: DesktopCopy = DesktopText.english,
    ): String {
        val login = if (loggedIn) copy.healthSignedIn else copy.healthSignedOut
        return "$status · $login · ${uptime(uptimeSeconds)}"
    }

    fun uptime(seconds: Long): String {
        val whole = seconds.coerceAtLeast(0)
        val hours = whole / 3600
        val minutes = (whole % 3600) / 60
        val secs = whole % 60
        return when {
            hours > 0 -> "${hours}h ${minutes}m"
            minutes > 0 -> "${minutes}m ${secs}s"
            else -> "${secs}s"
        }
    }

    @Serializable
    private data class Shown(
        val status: String,
        val rutracker_logged_in: Boolean,
        val uptime_s: Long,
    )
}

object HealthFetch {
    fun read(
        port: Int,
        copy: DesktopCopy = DesktopText.english,
        get: (String) -> String = ::getLocal,
    ): String? {
        if (port !in 1..65535) return null
        val body = try {
            get("http://127.0.0.1:$port/health")
        } catch (_: Exception) {
            return null
        }
        return HealthLine.fromBody(body, copy)
    }

    private fun getLocal(url: String): String {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = 200
        connection.readTimeout = 200
        connection.requestMethod = "GET"
        return connection.inputStream.bufferedReader().use { it.readText() }
    }
}
