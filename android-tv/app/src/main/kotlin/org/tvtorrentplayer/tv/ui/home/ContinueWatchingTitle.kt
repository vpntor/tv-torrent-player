package org.tvtorrentplayer.tv.ui.home

import org.tvtorrentplayer.tv.ui.details.ReleaseDetailsModel

object ContinueWatchingTitle {

    fun line(raw: String?): String {
        val title = ReleaseDetailsModel.couchTitle(raw)
        if (title.isEmpty()) return ""
        val mark = raw?.let { ReleaseDetailsModel.seriesChip(it) } ?: return title
        return "$mark · $title"
    }
}
