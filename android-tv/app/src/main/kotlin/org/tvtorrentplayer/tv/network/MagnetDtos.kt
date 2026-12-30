package org.tvtorrentplayer.tv.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MagnetRequest(
    val url: String,
    @SerialName("include_torrent") val includeTorrent: Boolean = false,
)

@Serializable
data class MagnetResponse(
    val url: String,
    val magnet: String,
    @SerialName("info_hash") val infoHash: String? = null,
    @SerialName("torrent_base64") val torrentBase64: String? = null,
    val seeders: Int = 0,
    val leechers: Int = 0,
    @SerialName("fetched_at") val fetchedAt: String? = null,
)
