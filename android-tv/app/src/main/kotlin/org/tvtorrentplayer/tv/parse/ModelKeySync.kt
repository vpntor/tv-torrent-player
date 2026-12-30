package org.tvtorrentplayer.tv.parse

object ModelKeySync {
    fun incoming(local: String, remote: String?): String? {
        val next = remote?.trim().orEmpty()
        if (next.isEmpty()) return null
        if (local.isNotBlank()) return null
        return next
    }
}
