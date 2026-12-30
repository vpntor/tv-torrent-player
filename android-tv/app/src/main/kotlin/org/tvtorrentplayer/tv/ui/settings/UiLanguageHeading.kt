package org.tvtorrentplayer.tv.ui.settings

object UiLanguageHeading {

    fun line(title: String, selectedLabel: String): String {
        if (selectedLabel.isBlank()) return title
        return "$title · $selectedLabel"
    }
}
