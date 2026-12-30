package org.tvtorrentplayer.tv.ui.details

object UnsupportedHeading {

    fun line(title: String, count: Int): String? {
        if (count <= 0) return null
        return "$title · $count"
    }
}
