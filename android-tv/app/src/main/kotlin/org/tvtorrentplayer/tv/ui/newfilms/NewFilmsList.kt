package org.tvtorrentplayer.tv.ui.newfilms

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.tvtorrentplayer.tv.search.NewFilmsResult
import org.tvtorrentplayer.tv.search.ReleaseMember
import org.tvtorrentplayer.tv.search.SearchTile

@Serializable
data class NewFilmsTileRecord(
    val id: String,
    val displayTitle: String,
    val year: Int? = null,
    val posterUrl: String? = null,
    val seeders: Int = 0,
    val leechers: Int = 0,
    val risky: Boolean = false,
    val audioLanguagesUnknown: Boolean = false,
    val unsupportedCodec: Boolean = false,
    val members: List<ReleaseMember> = emptyList(),
    val seederFloor: Int = 0,
)

@Serializable
data class NewFilmsListFile(
    val hiddenLargeReleases: Int = 0,
    val tiles: List<NewFilmsTileRecord> = emptyList(),
)

object NewFilmsList {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(ready: NewFilmsResult.Ready): String {
        val file = NewFilmsListFile(
            hiddenLargeReleases = ready.hiddenLargeReleases,
            tiles = ready.tiles.map { tile ->
                NewFilmsTileRecord(
                    id = tile.id,
                    displayTitle = tile.displayTitle,
                    year = tile.year,
                    posterUrl = tile.posterUrl,
                    seeders = tile.seeders,
                    leechers = tile.leechers,
                    risky = tile.risky,
                    audioLanguagesUnknown = tile.audioLanguagesUnknown,
                    unsupportedCodec = tile.unsupportedCodec,
                    members = tile.members,
                    seederFloor = tile.seederFloor,
                )
            },
        )
        return json.encodeToString(NewFilmsListFile.serializer(), file)
    }

    fun decode(year: Int, fetchedAtMs: Long, body: String): NewFilmsResult.Ready? {
        if (body.isBlank() || fetchedAtMs <= 0L) return null
        val file = try {
            json.decodeFromString(NewFilmsListFile.serializer(), body)
        } catch (_: Throwable) {
            return null
        }
        if (file.tiles.isEmpty()) return null
        val tiles = file.tiles.map { record ->
            SearchTile(
                id = record.id,
                displayTitle = record.displayTitle,
                year = record.year,
                posterUrl = record.posterUrl,
                seeders = record.seeders,
                leechers = record.leechers,
                risky = record.risky,
                audioLanguagesUnknown = record.audioLanguagesUnknown,
                unsupportedCodec = record.unsupportedCodec,
                members = record.members,
                seederFloor = record.seederFloor,
            )
        }
        return NewFilmsResult.Ready(year, tiles, file.hiddenLargeReleases, fetchedAtMs)
    }
}
