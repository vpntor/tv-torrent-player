package org.tvtorrentplayer.tv.ui.details

object ReleaseHeading {

    fun line(title: String, count: Int): String {
        if (count <= 0) return title
        return "$title · $count"
    }
}
