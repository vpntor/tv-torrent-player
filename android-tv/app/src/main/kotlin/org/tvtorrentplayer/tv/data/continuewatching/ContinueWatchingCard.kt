package org.tvtorrentplayer.tv.data.continuewatching

data class ContinueWatchingCard(
    val entry: ContinueWatchingEntry,
    val progressPercent: Int?,
    val progressLine: String?,
)
