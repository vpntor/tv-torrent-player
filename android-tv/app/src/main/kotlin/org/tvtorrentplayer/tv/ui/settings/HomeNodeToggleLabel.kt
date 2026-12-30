package org.tvtorrentplayer.tv.ui.settings

object HomeNodeToggleLabel {

    fun line(title: String, state: String): String {
        if (state.isBlank()) return title
        return "$title · $state"
    }
}
