package org.tvtorrentplayer.tv.download

import java.net.URLDecoder
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.tvtorrentplayer.tv.playback.TorrentFileSelector
import org.tvtorrentplayer.tv.series.InfoHashHex
import org.tvtorrentplayer.tv.series.TorrentFileMeta

internal sealed interface PhoneTorrentLink {
    class Magnet(val uri: String, val hash: String, val name: String?) : PhoneTorrentLink
    class Direct(val url: HttpUrl) : PhoneTorrentLink

    companion object {
        private val prefix = Regex("^(magnet:|https?://)", RegexOption.IGNORE_CASE)

        fun looksLikeLink(text: String) = prefix.containsMatchIn(text)

        fun parse(text: String): PhoneTorrentLink? {
            if (text.length !in 1..16384 || text.any { it.isISOControl() || it == '\uFFFD' }) return null
            if (!text.startsWith("magnet:?", ignoreCase = true)) {
                if (!looksLikeLink(text) || text.any { it.isWhitespace() }) return null
                val url = text.toHttpUrlOrNull() ?: return null
                if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
                return Direct(url)
            }

            var hash: String? = null
            var title: String? = null
            val extra = mutableListOf<String>()
            for (part in text.substringAfter('?').substringBefore('#').split('&')) {
                val key = part.substringBefore('=').lowercase()
                val raw = part.substringAfter('=', "")
                val value = try {
                    URLDecoder.decode(raw, "UTF-8")
                } catch (_: IllegalArgumentException) {
                    return null
                }
                if (value.any { it.isISOControl() || it == '\uFFFD' }) return null
                when {
                    key == "xt" && value.startsWith("urn:btih:", true) -> {
                        if ('&' in value || '?' in value) return null
                        val next = InfoHashHex.fromMagnet("magnet:?xt=$value") ?: return null
                        if (next.all { it == '0' } || hash != null && hash != next) return null
                        hash = next
                    }
                    key == "dn" -> if (title == null) title = value.trim().takeIf { it.isNotEmpty() }?.take(200)
                    key == "tr" || key == "x.pe" -> if (raw.isNotBlank()) extra += "&$key=$raw"
                }
            }
            val id = hash ?: return null

            return Magnet("magnet:?xt=urn:btih:$id" + extra.joinToString(""), id, title)
        }
    }
}

internal fun phoneVideoTitle(files: List<TorrentFileMeta>, name: String?): String? {
    val videos = files.filter {
        it.sizeBytes > 0 && TorrentFileSelector.isVideoPath(it.path) && !TorrentFileSelector.isSamplePath(it.path)
    }
    if (videos.isEmpty()) return null
    val path = videos.first().path.replace('\\', '/')
    val folder = path.substringBefore('/').takeIf { videos.size > 1 && '/' in path }
    return (name ?: folder ?: path.substringAfterLast('/').substringBeforeLast('.'))
        .filterNot { it.isISOControl() }.trim().take(200).ifBlank { path.substringAfterLast('/').take(200) }
}
