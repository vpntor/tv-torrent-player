package org.tvtorrentplayer.tv.ui.search

object SearchLanguageChip {

    fun line(label: String, onWord: String, selected: Boolean): String {
        if (!selected) return label
        if (onWord.isBlank()) return "✓ $label"
        return "✓ $label · $onWord"
    }
}
