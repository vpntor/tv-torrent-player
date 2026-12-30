package org.tvtorrentplayer.tv.ui.search

object SearchResultsLanguage {

    fun line(heading: String, language: String): String {
        if (language.isBlank()) return heading
        return "$heading · $language"
    }
}
