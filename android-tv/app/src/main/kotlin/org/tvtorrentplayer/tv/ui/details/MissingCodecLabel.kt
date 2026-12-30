package org.tvtorrentplayer.tv.ui.details

object MissingCodecLabel {

    fun line(names: List<String>): String? {
        if (names.isEmpty()) return null
        return names.joinToString(", ")
    }
}
