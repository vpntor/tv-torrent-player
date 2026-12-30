package org.tvtorrentplayer.desktop.download

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.tvtorrentplayer.desktop.DesktopCopy
import org.tvtorrentplayer.desktop.DesktopText
import org.tvtorrentplayer.desktop.settings.isUserPort
import java.net.HttpURLConnection
import java.net.URI
import java.util.Locale
import kotlin.math.roundToInt

enum class DownloadPhase {
    Stopped,
    Loading,
    Ready,
    Unreachable,
}

data class DownloadRow(
    val infoHash: String,
    val title: String,
    val progressText: String,
    val stateText: String,
    val savePath: String,
)

data class DownloadsSnapshot(
    val phase: DownloadPhase,
    val rows: List<DownloadRow> = emptyList(),
    val freeText: String? = null,
    val storagePath: String? = null,
) {
    companion object {
        fun stopped(): DownloadsSnapshot = DownloadsSnapshot(DownloadPhase.Stopped)
        fun loading(): DownloadsSnapshot = DownloadsSnapshot(DownloadPhase.Loading)
        fun unreachable(): DownloadsSnapshot = DownloadsSnapshot(DownloadPhase.Unreachable)
    }
}

object DownloadFetch {
    fun reachable(owned: Boolean, portTaken: Boolean, port: Int): Boolean =
        isUserPort(port) && (owned || portTaken)

    fun load(
        port: Int,
        owned: Boolean,
        portTaken: Boolean,
        copy: DesktopCopy = DesktopText.english,
        get: (String) -> String = ::getLocal,
    ): DownloadsSnapshot {
        if (!reachable(owned, portTaken, port)) return DownloadsSnapshot.stopped()
        val listBody = try {
            get("http://127.0.0.1:$port/downloads")
        } catch (_: Exception) {
            null
        }
        val storageBody = try {
            get("http://127.0.0.1:$port/storage")
        } catch (_: Exception) {
            null
        }
        return DownloadList.present(listBody, storageBody, copy)
    }

    fun remove(
        port: Int,
        infoHash: String,
        delete: (String) -> Boolean = ::deleteLocal,
    ): Boolean {
        if (!isUserPort(port)) return false
        val hash = infoHash.trim().lowercase()
        if (!INFO_HASH.matches(hash)) return false
        return try {
            delete("http://127.0.0.1:$port/downloads/$hash")
        } catch (_: Exception) {
            false
        }
    }

    private fun getLocal(url: String): String {
        val connection = open(url, "GET", timeout(url))
        try {
            val code = connection.responseCode
            if (code != 200) {
                connection.errorStream?.close()
                error("http $code")
            }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun deleteLocal(url: String): Boolean {
        val connection = open(url, "DELETE", 10_000)
        try {
            val code = connection.responseCode
            val stream = if (code == 200) connection.inputStream else connection.errorStream
            stream?.close()
            return code == 200
        } finally {
            connection.disconnect()
        }
    }

    private fun open(url: String, method: String, timeoutMs: Int): HttpURLConnection {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = timeoutMs
        connection.readTimeout = timeoutMs
        connection.requestMethod = method
        return connection
    }

    private fun timeout(url: String): Int = when {
        url.endsWith("/storage") -> 3_000
        else -> 5_000
    }
}

object DownloadList {
    private val json = Json { ignoreUnknownKeys = true }

    fun present(
        listBody: String?,
        storageBody: String?,
        copy: DesktopCopy = DesktopText.english,
    ): DownloadsSnapshot {
        if (listBody == null) return DownloadsSnapshot.unreachable()
        val items = try {
            json.decodeFromString<DownloadsBody>(listBody).downloads
        } catch (_: Exception) {
            return DownloadsSnapshot.unreachable()
        }
        val storage = storageBody?.let { parseStorage(it) }
        return DownloadsSnapshot(
            phase = DownloadPhase.Ready,
            rows = items.mapNotNull { it.toRow(copy) },
            freeText = storage?.let { copy.freeSpace.format(formatBytes(it.freeBytes)) },
            storagePath = storage?.savePath?.takeIf { it.isNotBlank() },
        )
    }

    fun percent(progress: Double): String {
        if (progress.isNaN()) return "0%"
        val pct = (progress.coerceIn(0.0, 1.0) * 100.0).roundToInt()
        return "$pct%"
    }

    fun formatBytes(bytes: Long): String {
        val gb = bytes.coerceAtLeast(0L).toDouble() / (1024.0 * 1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f GB", gb)
    }

    private fun parseStorage(body: String): StorageBody? = try {
        json.decodeFromString<StorageBody>(body)
    } catch (_: Exception) {
        null
    }

    private fun ItemBody.toRow(copy: DesktopCopy): DownloadRow? {
        val hash = info_hash.trim().lowercase()
        if (!INFO_HASH.matches(hash)) return null
        return DownloadRow(
            infoHash = hash,
            title = title.trim().ifBlank { hash },
            progressText = percent(progress),
            stateText = stateWord(seeding, copy),
            savePath = save_path,
        )
    }

    private fun stateWord(seeding: String, copy: DesktopCopy): String = when (seeding.trim().lowercase()) {
        "seeding" -> copy.seeding
        "downloading" -> copy.downloading
        else -> seeding.trim().ifBlank { copy.downloading }
    }

    @Serializable
    private data class DownloadsBody(
        val downloads: List<ItemBody> = emptyList(),
    )

    @Serializable
    private data class ItemBody(
        val info_hash: String = "",
        val title: String = "",
        val progress: Double = 0.0,
        val save_path: String = "",
        val seeding: String = "",
    )

    @Serializable
    private data class StorageBody(
        @SerialName("free_bytes") val freeBytes: Long = 0,
        @SerialName("save_path") val savePath: String = "",
    )
}

private val INFO_HASH = Regex("^[0-9a-f]{40}$")
