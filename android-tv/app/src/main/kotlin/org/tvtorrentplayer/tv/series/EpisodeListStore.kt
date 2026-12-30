package org.tvtorrentplayer.tv.series

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.tvtorrentplayer.tv.search.SeriesEpisode
import org.tvtorrentplayer.tv.search.SeriesSeason
import java.io.File
import java.security.MessageDigest

class EpisodeListStore(root: File) {
    private val dir = File(root, "lists")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = true }

    fun read(releaseUrl: String): SavedEpisodeList? {
        if (releaseUrl.isBlank()) return null
        val file = fileFor(releaseUrl)
        if (!file.isFile || file.length() <= 0L) return null
        return try {
            val stored = json.decodeFromString(StoredEpisodeList.serializer(), file.readText())
            if (stored.seasons.isEmpty()) null else stored.toSaved()
        } catch (_: Exception) {
            null
        }
    }

    fun write(releaseUrl: String, infoHash: String, magnet: String, seasons: List<SeriesSeason>) {
        if (releaseUrl.isBlank() || infoHash.isBlank() || magnet.isBlank() || seasons.isEmpty()) return
        try {
            dir.mkdirs()
            val text = json.encodeToString(
                StoredEpisodeList(
                    infoHash = infoHash,
                    magnet = magnet,
                    seasons = seasons.map { season ->
                        StoredSeason(
                            season = season.season,
                            episodes = season.episodes.map { episode ->
                                StoredEpisode(
                                    season = episode.season,
                                    episode = episode.episode,
                                    episodeEnd = episode.episodeEnd,
                                    fileIndex = episode.fileIndex,
                                    path = episode.path,
                                    sizeBytes = episode.sizeBytes,
                                )
                            },
                        )
                    },
                ),
            )
            val dest = fileFor(releaseUrl)
            val tmp = File(dir, dest.name + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(dest)) {
                dest.writeText(text)
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }

    fun remove(releaseUrl: String) {
        if (releaseUrl.isBlank()) return
        try {
            fileFor(releaseUrl).delete()
        } catch (_: Exception) {
        }
    }

    private fun fileFor(releaseUrl: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(releaseUrl.toByteArray(Charsets.UTF_8))
        val name = digest.joinToString("") { "%02x".format(it) }
        return File(dir, "$name.json")
    }

    private fun StoredEpisodeList.toSaved(): SavedEpisodeList = SavedEpisodeList(
        infoHash = infoHash,
        magnet = magnet,
        seasons = seasons.map { season ->
            SeriesSeason(
                season = season.season,
                episodes = season.episodes.map { episode ->
                    SeriesEpisode(
                        season = episode.season,
                        episode = episode.episode,
                        episodeEnd = episode.episodeEnd,
                        fileIndex = episode.fileIndex,
                        path = episode.path,
                        sizeBytes = episode.sizeBytes,
                    )
                },
            )
        },
    )
}

data class SavedEpisodeList(
    val infoHash: String,
    val magnet: String,
    val seasons: List<SeriesSeason>,
)

@Serializable
private data class StoredEpisodeList(
    val infoHash: String,
    val magnet: String,
    val seasons: List<StoredSeason> = emptyList(),
)

@Serializable
private data class StoredSeason(
    val season: Int? = null,
    val episodes: List<StoredEpisode> = emptyList(),
)

@Serializable
private data class StoredEpisode(
    val season: Int? = null,
    val episode: Int? = null,
    val episodeEnd: Int? = null,
    val fileIndex: Int,
    val path: String = "",
    val sizeBytes: Long = 0L,
)
