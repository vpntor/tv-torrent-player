package org.tvtorrentplayer.tv.ui.settings

object UiLanguageCardLabel {

    fun line(title: String, language: String): String {
        if (language.isBlank()) return title
        return "$title · $language"
    }
}
