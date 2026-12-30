package org.tvtorrentplayer.tv.ui.bookmarks

object BookmarkFloor {

    fun line(heading: String, floor: Int): String {
        if (floor <= 0) return heading
        return "$heading · $floor"
    }
}
