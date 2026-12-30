package org.tvtorrentplayer.tv.download

import java.io.File
import org.tvtorrentplayer.tv.series.InfoHashHex

internal object LegacyDownloads {
    fun onTv(path: File, privateFiles: File, emulatedFiles: File?): Boolean {
        val child = path.normalize()
        return child.startsWith(privateFiles) || (emulatedFiles != null && child.startsWith(emulatedFiles))
    }

    fun link(entries: List<LibraryEntry>, history: List<Pair<String, String?>>): List<LibraryEntry> {
        val urls = history.mapNotNull { (url, magnet) ->
            val hash = InfoHashHex.fromMagnet(magnet.orEmpty()) ?: return@mapNotNull null
            if (url.isBlank()) null else hash to url
        }.groupBy({ it.first }, { it.second })
        return entries.map { entry ->
            val match = urls[entry.infoHash.lowercase()]?.distinct()?.singleOrNull()
            if (entry.releaseUrl.isNotEmpty() || match == null) entry else entry.copy(releaseUrl = match)
        }
    }
}
