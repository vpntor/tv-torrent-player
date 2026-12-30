package org.tvtorrentplayer.tv.ui.details

object ReleaseRowSize {

    fun line(title: String, size: String): String {
        if (size.isBlank()) return title
        return "$title · $size"
    }
}
