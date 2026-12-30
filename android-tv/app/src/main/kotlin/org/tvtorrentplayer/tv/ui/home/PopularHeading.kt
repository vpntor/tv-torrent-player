package org.tvtorrentplayer.tv.ui.home

object PopularHeading {

    fun line(title: String, count: Int): String {
        if (count <= 0) return title
        return "$title · $count"
    }
}
