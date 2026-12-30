package org.tvtorrentplayer.tv.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SearchRequest(
    val query: String,
    val page: Int = 1,
)

@Serializable
data class SearchResponse(
    val query: String,
    val page: Int,
    @SerialName("total_pages") val totalPages: Int = 1,
    @SerialName("fetched_at") val fetchedAt: String? = null,
    val results: List<SearchResultItem> = emptyList(),
)

@Serializable
data class SearchResultItem(
    val url: String,
    @SerialName("title_raw") val titleRaw: String,
    @SerialName("forum_id") val forumId: Int? = null,
    @SerialName("size_bytes") val sizeBytes: Long? = null,
    val seeders: Int,
    val leechers: Int,
    @SerialName("quality_tags") val qualityTags: List<String> = emptyList(),
    val record: NormalizedRecord? = null,
)
