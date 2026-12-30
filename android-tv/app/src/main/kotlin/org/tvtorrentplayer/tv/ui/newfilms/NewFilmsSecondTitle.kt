package org.tvtorrentplayer.tv.ui.newfilms

object NewFilmsSecondTitle {

    fun line(heading: String, title: String): String {
        if (title.isBlank()) return heading
        return "$heading · $title"
    }
}
