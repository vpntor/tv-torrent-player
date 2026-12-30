package org.tvtorrentplayer.tv.ui.settings

import org.tvtorrentplayer.tv.playback.tracks.PlaybackCodecRule

object DeviceCodecLine {

    private val preferred = listOf(
        "H.264",
        "HEVC",
        "AV1",
        "VP9",
        "Dolby Vision",
        "MPEG-4",
        "AAC",
        "AC-3",
        "E-AC-3",
        "DTS",
        "DTS-HD",
        "TrueHD",
        "MP3",
        "FLAC",
        "Opus",
        "Vorbis",
    )

    private val preferredSet = preferred.toSet()

    fun names(mimes: Collection<String>): String {
        if (mimes.isEmpty()) return ""
        val kept = LinkedHashSet<String>()
        for (mime in mimes) {
            val name = PlaybackCodecRule.displayName(mime)
            if (name.isBlank() || name.contains("/")) continue
            kept.add(name)
        }
        if (kept.isEmpty()) return ""
        val ordered = ArrayList<String>(kept.size)
        for (name in preferred) {
            if (name in kept) ordered.add(name)
        }
        for (name in kept) {
            if (name !in preferredSet) ordered.add(name)
        }
        return ordered.joinToString(", ")
    }
}
