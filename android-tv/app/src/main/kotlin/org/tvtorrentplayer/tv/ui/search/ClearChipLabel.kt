package org.tvtorrentplayer.tv.ui.search

object ClearChipLabel {

    fun line(clear: String, count: Int): String {
        if (count <= 0) return clear
        return "$clear · $count"
    }
}
