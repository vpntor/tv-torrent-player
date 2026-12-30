package org.tvtorrentplayer.tv.playback

import com.frostwire.jlibtorrent.TorrentInfo
import org.tvtorrentplayer.tv.network.SubtitleTrackEntry
import org.tvtorrentplayer.tv.playback.tracks.Iso639
import java.util.Locale

data class ExternalSubtitleFile(
    val fileIndex: Int,
    val path: String,
    val mimeType: String,
    val language: String,
)

object ExternalSubtitleResolver {

    private val subExtensions = mapOf(
        "srt" to "application/x-subrip",
        "ass" to "text/x-ass",
        "ssa" to "text/x-ass",
        "sub" to "application/x-subrip",
        "sup" to "application/x-pgs",
    )

    fun matchExternalFiles(
        torrentInfo: TorrentInfo,
        subtitleTracks: List<SubtitleTrackEntry>,
    ): List<ExternalSubtitleFile> {
        val files = torrentInfo.files()
        val externalMeta = subtitleTracks.filter { it.delivery == "external" }
        if (externalMeta.isEmpty()) return emptyList()
        val candidates = buildList {
            for (i in 0 until files.numFiles()) {
                val path = files.filePath(i)
                if (TorrentFileSelector.isSamplePath(path)) continue
                val ext = path.substringAfterLast('.', "").lowercase()
                if (ext !in subExtensions.keys) continue
                add(i to path)
            }
        }
        val out = mutableListOf<ExternalSubtitleFile>()
        for (meta in externalMeta) {
            val lang = meta.language
            val fmt = meta.format?.lowercase()
            val match = candidates.firstOrNull { (_, path) ->
                val ext = path.substringAfterLast('.', "").lowercase()
                val fmtOk = fmt == null || ext == fmt || (fmt == "vobsub" && ext == "sub")
                fmtOk && pathHintsLanguage(path, lang)
            } ?: candidates.firstOrNull { (_, path) ->
                val ext = path.substringAfterLast('.', "").lowercase()
                fmt == null || ext == fmt
            }
            if (match != null) {
                val ext = match.second.substringAfterLast('.', "").lowercase()
                out += ExternalSubtitleFile(
                    fileIndex = match.first,
                    path = match.second,
                    mimeType = subExtensions[ext] ?: "application/x-subrip",
                    language = lang,
                )
            }
        }
        return out.distinctBy { it.fileIndex }
    }

    private fun pathHintsLanguage(path: String, lang: String): Boolean {
        val lower = path.lowercase(Locale.ROOT)
        val iso = Iso639.toIso6391(lang) ?: lang
        if (lower.contains(".$iso.") || lower.contains("_$iso.") || lower.contains("-$iso.")) return true
        return when (iso) {
            "ru" -> lower.contains("russian") || lower.contains("rus")
            "en" -> lower.contains("english") || lower.contains("eng")
            "uk" -> lower.contains("ukrainian") || lower.contains("ukr")
            else -> false
        }
    }
}
