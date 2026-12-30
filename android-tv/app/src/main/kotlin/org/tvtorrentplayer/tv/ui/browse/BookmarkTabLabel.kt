package org.tvtorrentplayer.tv.ui.browse

object BookmarkTabLabel {

    fun line(tab: String, count: Int): String {
        if (count <= 0) return tab
        return "$tab · $count"
    }
}
