package org.tvtorrentplayer.tv.ui.settings

object UpstreamCardLabel {

    fun line(title: String, detail: String): String {
        if (detail.isBlank()) return title
        return "$title · $detail"
    }
}
