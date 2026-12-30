package org.tvtorrentplayer.tv.ui.settings

object AudioPickerHeading {

    fun line(title: String, selected: Int): String {
        if (selected <= 0) return title
        return "$title · $selected"
    }
}
