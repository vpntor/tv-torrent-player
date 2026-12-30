package org.tvtorrentplayer.tv.ui.settings

object SettingsAudioLine {

    fun line(labels: List<String>): String {
        val kept = ArrayList<String>()
        for (label in labels) {
            val trimmed = label.trim()
            if (trimmed.isNotEmpty()) kept.add(trimmed)
        }
        if (kept.isEmpty()) return ""
        return kept.joinToString(", ")
    }
}
