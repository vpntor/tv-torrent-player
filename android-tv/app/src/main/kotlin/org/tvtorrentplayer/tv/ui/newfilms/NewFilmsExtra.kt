package org.tvtorrentplayer.tv.ui.newfilms

object NewFilmsExtra {

    fun line(title: String, hidden: Int): String {
        if (hidden <= 0) return title
        return "$title · $hidden"
    }
}
