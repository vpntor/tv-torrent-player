package org.tvtorrentplayer.tv.ui.settings

object ParseModelCardLabel {

    fun line(title: String, detail: String): String {
        if (detail.isBlank()) return title
        return "$title · $detail"
    }
}
