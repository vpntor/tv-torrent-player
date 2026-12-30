package org.tvtorrentplayer.tv.ui.bookmarks

object BookmarkRemoveLabel {

    fun line(remove: String, title: String): String {
        if (title.isBlank()) return remove
        return "$remove · $title"
    }
}
