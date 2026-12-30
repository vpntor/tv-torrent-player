package org.tvtorrentplayer.tv.ui.newfilms

object NewFilmsStatusCount {

    fun line(status: String, count: Int): String {
        if (count <= 0) return status
        return "$status · $count"
    }
}
