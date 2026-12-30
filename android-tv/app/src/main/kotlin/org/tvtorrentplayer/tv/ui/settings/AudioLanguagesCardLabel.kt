package org.tvtorrentplayer.tv.ui.settings

object AudioLanguagesCardLabel {

    fun line(title: String, languages: String): String {
        if (languages.isBlank()) return title
        return "$title · $languages"
    }
}
