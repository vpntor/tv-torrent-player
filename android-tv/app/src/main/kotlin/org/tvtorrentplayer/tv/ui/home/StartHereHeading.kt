package org.tvtorrentplayer.tv.ui.home

object StartHereHeading {

    fun line(header: String, action: String): String {
        if (action.isBlank()) return header
        return "$header · $action"
    }
}
