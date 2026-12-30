package org.tvtorrentplayer.tv.ui.bookmarks

object BookmarkHeading {

    fun line(title: String, count: Int): String {
        if (count <= 0) return title
        return "$title · $count"
    }
}
