package org.tvtorrentplayer.tv.download

import java.util.Locale

object StorageLine {
    fun subtitle(targetName: String, freeBytes: Long?): String {
        if (freeBytes == null || freeBytes < 0L) return targetName
        return "$targetName · ${format(freeBytes)}"
    }

    fun format(bytes: Long): String {
        val gb = bytes.coerceAtLeast(0L).toDouble() / (1024.0 * 1024.0 * 1024.0)
        return String.format(Locale.getDefault(), "%.1f GB", gb)
    }
}
