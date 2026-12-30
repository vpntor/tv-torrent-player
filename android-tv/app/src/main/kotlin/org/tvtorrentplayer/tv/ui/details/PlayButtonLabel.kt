package org.tvtorrentplayer.tv.ui.details

object PlayButtonLabel {

    fun label(playLabel: String, missingNames: List<String>): String {
        return MissingCodecLabel.line(missingNames) ?: playLabel
    }
}
