package org.tvtorrentplayer.tv.ui.settings

object PathCardLabel {

    fun line(title: String, path: String): String {
        if (path.isBlank()) return title
        return "$title · $path"
    }
}
