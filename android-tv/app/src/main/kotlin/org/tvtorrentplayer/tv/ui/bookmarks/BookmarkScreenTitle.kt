package org.tvtorrentplayer.tv.ui.bookmarks

object BookmarkScreenTitle {

    fun line(heading: String, title: String): String {
        if (title.isBlank()) return heading
        return "$heading · $title"
    }
}
