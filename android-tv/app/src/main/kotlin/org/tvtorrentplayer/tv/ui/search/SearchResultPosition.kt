package org.tvtorrentplayer.tv.ui.search

internal data class SearchResultPosition(val id: String, val index: Int) {
    fun resolve(count: Int, idAt: (Int) -> String): Int? {
        if (count == 0) return null
        if (index in 0 until count && idAt(index) == id) return index
        return (0 until count).firstOrNull { idAt(it) == id } ?: index.coerceIn(0, count - 1)
    }
}
