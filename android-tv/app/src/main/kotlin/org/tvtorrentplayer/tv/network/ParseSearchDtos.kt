package org.tvtorrentplayer.tv.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ParseSearchRequest(
    val query: String,
    val results: List<ParseSearchResultInput> = emptyList(),
    @SerialName("force_refresh") val forceRefresh: Boolean = false,
)

@Serializable
data class ParseSearchResultInput(
    val url: String,
    @SerialName("title_raw") val titleRaw: String,
    @SerialName("size_bytes") val sizeBytes: Long? = null,
    val seeders: Int? = null,
    val leechers: Int? = null,
)

@Serializable
data class ParseSearchResponse(
    @SerialName("search_parse_version") val searchParseVersion: String = "v1",
    val query: ParseSearchQueryObject? = null,
    val films: List<ParseSearchFilmEntity> = emptyList(),
    val rows: List<ParseSearchResultRow> = emptyList(),
    val errors: List<ParseSearchErrorItem> = emptyList(),
)

@Serializable
data class ParseSearchQueryObject(
    val title: String = "",
    @SerialName("original_title") val originalTitle: String? = null,
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    @SerialName("quality_prefs") val qualityPrefs: List<String> = emptyList(),
    @SerialName("language_prefs") val languagePrefs: List<String> = emptyList(),
    val confidence: Double = 0.0,
    val source: String = "fallback",
)

@Serializable
data class ParseSearchFilmEntity(
    @SerialName("film_key") val filmKey: String,
    val titles: List<String> = emptyList(),
    val year: Int? = null,
    @SerialName("imdb_like_id") val imdbLikeId: String? = null,
)

@Serializable
data class ParseSearchResultRow(
    val url: String,
    @SerialName("title_raw") val titleRaw: String = "",
    @SerialName("film_key") val filmKey: String,
    val titles: List<String> = emptyList(),
    val year: Int? = null,
    @SerialName("imdb_like_id") val imdbLikeId: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    @SerialName("quality_tags") val qualityTags: List<String> = emptyList(),
    @SerialName("language_hints") val languageHints: List<String> = emptyList(),
    val confidence: Double = 0.0,
    val source: String = "fallback",
)

@Serializable
data class ParseSearchErrorItem(
    val code: String,
    val message: String,
    val retryable: Boolean = false,
)
