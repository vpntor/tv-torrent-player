package org.tvtorrentplayer.tv.search

import kotlinx.serialization.Serializable
import org.tvtorrentplayer.tv.network.NormalizedRecord
import org.tvtorrentplayer.tv.network.NormalizeItemError

data class SearchTile(
    val id: String,
    val displayTitle: String,
    val year: Int?,
    val posterUrl: String?,
    val seeders: Int,
    val leechers: Int,
    val risky: Boolean,
    val audioLanguagesUnknown: Boolean,
    val unsupportedCodec: Boolean,
    val members: List<ReleaseMember>,
    val seederFloor: Int = 0,
)

@Serializable
data class ReleaseMember(
    val url: String,
    val titleRaw: String,
    val sizeBytes: Long?,
    val seeders: Int,
    val leechers: Int,
    val qualityTags: List<String>,
    val record: NormalizedRecord?,
    val normalizeError: NormalizeItemError?,
    val filmKey: String? = null,
)

data class FilmGroupKey(val cleanTitle: String, val year: Int)

sealed class SearchUiState {
    data object Idle : SearchUiState()
    data object Loading : SearchUiState()
    data class Results(
        val query: String,
        val tiles: List<SearchTile>,
        val normalizing: Boolean,
        val normalizeStatus: String? = null,
        val suggestions: List<String> = emptyList(),
        val hiddenLargeReleases: Int = 0,
    ) : SearchUiState()

    data class Error(
        val code: String,
        val message: String,
        val retryable: Boolean,
        val isNothingFound: Boolean = false,
    ) : SearchUiState()
}
