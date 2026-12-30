package org.tvtorrentplayer.tv.trailer

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class TmdbHit(
    val kind: String,
    val id: Int,
)

object TmdbTrailerParse {

    private val json = Json { ignoreUnknownKeys = true }

    fun find(body: String): TmdbHit? {
        val root = root(body) ?: return null
        firstId(root, "movie_results")?.let { return TmdbHit("movie", it) }
        firstId(root, "tv_results")?.let { return TmdbHit("tv", it) }
        return null
    }

    fun search(body: String, title: String, year: Int, kind: String): TmdbHit? {
        val root = root(body) ?: return null
        val wanted = TrailerQuery.fold(title)
        if (wanted.isEmpty()) return null
        val hits = root["results"]?.jsonArray.orEmpty().mapNotNull { element ->
            val row = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
            val id = row["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val rowYear = yearOf(row.str("release_date")) ?: yearOf(row.str("first_air_date"))
            if (rowYear != year) return@mapNotNull null
            val names = listOf(row.str("title"), row.str("name"), row.str("original_title"), row.str("original_name"))
            if (names.none { TrailerQuery.fold(it) == wanted }) return@mapNotNull null
            id
        }.distinct()
        val id = hits.singleOrNull() ?: return null
        return TmdbHit(kind, id)
    }

    fun videos(body: String): List<TrailerClip> {
        val root = root(body) ?: return emptyList()
        return root["results"]?.jsonArray.orEmpty().mapNotNull { element ->
            val row = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
            TrailerClip(
                site = row.str("site"),
                type = row.str("type"),
                language = row.str("iso_639_1"),
                youtubeKey = row.str("key"),
                official = row["official"]?.jsonPrimitive?.booleanOrNull ?: false,
            )
        }
    }

    private fun root(body: String) = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()

    private fun firstId(root: kotlinx.serialization.json.JsonObject, field: String): Int? =
        root[field]?.jsonArray?.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.intOrNull

    private fun yearOf(date: String): Int? = date.take(4).toIntOrNull()

    private fun kotlinx.serialization.json.JsonObject.str(field: String): String =
        this[field]?.jsonPrimitive?.contentOrNull.orEmpty()
}
