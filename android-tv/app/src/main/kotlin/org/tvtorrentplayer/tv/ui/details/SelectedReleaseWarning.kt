package org.tvtorrentplayer.tv.ui.details

object SelectedReleaseWarning {

    fun text(names: List<String>, generic: String): String {
        return MissingCodecLabel.line(names) ?: generic
    }
}
