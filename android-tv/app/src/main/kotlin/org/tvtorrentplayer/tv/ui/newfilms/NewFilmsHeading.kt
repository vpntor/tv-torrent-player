package org.tvtorrentplayer.tv.ui.newfilms

object NewFilmsHeading {

    fun line(title: String, count: Int): String {
        if (count <= 0) return title
        return "$title · $count"
    }
}
