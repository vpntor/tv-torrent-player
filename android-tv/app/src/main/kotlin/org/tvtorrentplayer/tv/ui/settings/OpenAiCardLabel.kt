package org.tvtorrentplayer.tv.ui.settings

object OpenAiCardLabel {

    fun line(title: String, url: String): String {
        if (url.isBlank()) return title
        return "$title · $url"
    }
}
