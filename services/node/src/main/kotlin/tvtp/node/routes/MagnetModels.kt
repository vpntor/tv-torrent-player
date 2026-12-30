package tvtp.node.routes

import kotlinx.serialization.Serializable

@Serializable
data class MagnetResponse(
    val url: String,
    val magnet: String,
    val info_hash: String?,
    val torrent_base64: String?,
    val seeders: Int,
    val leechers: Int,
    val fetched_at: String,
)
