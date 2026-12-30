package org.tvtorrentplayer.tv.ui.details

object SavedTitle {

    fun line(heading: String, savedLabel: String, saved: Boolean): String {
        if (!saved || savedLabel.isBlank()) return heading
        return "$heading · $savedLabel"
    }
}
