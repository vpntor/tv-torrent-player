package org.tvtorrentplayer.tv.ui.search

object AudioFilterHeading {

    fun line(header: String, selectedLabels: List<String>): String {
        val labels = selectedLabels.map { it.trim() }.filter { it.isNotEmpty() }
        if (labels.isEmpty()) return header
        return "$header · ${labels.joinToString(", ")}"
    }
}
