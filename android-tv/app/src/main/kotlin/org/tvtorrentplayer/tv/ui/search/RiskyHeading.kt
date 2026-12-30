package org.tvtorrentplayer.tv.ui.search

object RiskyHeading {

    fun line(title: String, count: Int): String? {
        if (count <= 0) return null
        return "$title · $count"
    }
}
