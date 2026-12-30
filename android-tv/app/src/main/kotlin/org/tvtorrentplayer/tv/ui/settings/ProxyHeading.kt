package org.tvtorrentplayer.tv.ui.settings

object ProxyHeading {

    fun line(header: String, state: String): String {
        if (state.isBlank()) return header
        return "$header · $state"
    }
}
