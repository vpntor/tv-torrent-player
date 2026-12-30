package org.tvtorrentplayer.tv.ui.details

object BookmarkActionLabel {

    fun line(action: String, title: String): String {
        if (title.isBlank()) return action
        return "$action · $title"
    }
}
