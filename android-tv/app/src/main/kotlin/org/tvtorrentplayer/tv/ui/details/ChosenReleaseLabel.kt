package org.tvtorrentplayer.tv.ui.details

object ChosenReleaseLabel {

    fun label(playsThis: String, missingNames: List<String>): String {
        return MissingCodecLabel.line(missingNames.filter { it.isNotBlank() }) ?: playsThis
    }
}
