package org.tvtorrentplayer.tv.series

data class TorrentFileMeta(
    val index: Int,
    val path: String,
    val sizeBytes: Long,
)

data class TorrentMetadata(
    val infoHash: String,
    val files: List<TorrentFileMeta>,
    val torrentBytes: ByteArray,
)
