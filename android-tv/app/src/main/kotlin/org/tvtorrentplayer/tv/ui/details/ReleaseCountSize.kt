package org.tvtorrentplayer.tv.ui.details

object ReleaseCountSize {

    fun line(heading: String, size: String): String {
        if (size.isBlank()) return heading
        return "$heading · $size"
    }
}
