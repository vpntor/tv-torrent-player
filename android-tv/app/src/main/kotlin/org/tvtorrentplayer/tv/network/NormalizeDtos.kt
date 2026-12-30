package org.tvtorrentplayer.tv.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class NormalizeRequest(
    val urls: List<String>,
    @SerialName("force_refresh") val forceRefresh: Boolean = false,
)

@Serializable
data class NormalizeResponse(
    @SerialName("prompt_version") val promptVersion: String? = null,
    val items: List<NormalizeItem> = emptyList(),
)

@Serializable
data class NormalizeItem(
    val url: String,
    val cache: String? = null,
    val record: NormalizedRecord? = null,
    val error: NormalizeItemError? = null,
)

@Serializable
data class NormalizeItemError(
    val code: String,
    val message: String,
    val retryable: Boolean = false,
)
