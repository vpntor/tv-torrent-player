package org.tvtorrentplayer.tv.ui.settings

object ParseHeading {

    fun line(header: String, detail: String): String {
        if (detail.isBlank()) return header
        return "$header · $detail"
    }
}
