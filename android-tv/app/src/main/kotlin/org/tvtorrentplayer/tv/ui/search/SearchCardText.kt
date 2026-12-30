package org.tvtorrentplayer.tv.ui.search

import org.tvtorrentplayer.tv.ui.details.ReleaseDetailsModel

object SearchCardText {

    fun titleLine(displayTitle: String, year: Int?, titleRaw: String?): String {
        val titled = if (year != null) "$displayTitle ($year)" else displayTitle
        val mark = titleRaw?.let { ReleaseDetailsModel.seriesChip(it) } ?: return titled
        return "$mark · $titled"
    }
}
