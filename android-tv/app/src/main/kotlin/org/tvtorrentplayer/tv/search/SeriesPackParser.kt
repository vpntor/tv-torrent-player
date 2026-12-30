package org.tvtorrentplayer.tv.search

import org.tvtorrentplayer.tv.playback.SelectedTorrentFile
import org.tvtorrentplayer.tv.playback.TorrentFileSelector

data class SeriesPackFile(
    val fileIndex: Int,
    val path: String,
    val sizeBytes: Long,
)

data class SeriesEpisode(
    val season: Int?,
    val episode: Int?,
    val episodeEnd: Int?,
    val fileIndex: Int,
    val path: String,
    val sizeBytes: Long,
)

data class SeriesSeason(
    val season: Int?,
    val episodes: List<SeriesEpisode>,
)

object SeriesPackParser {

    private val seasonAndEpisode = Regex(
        """(?i)(?<![0-9A-Za-z])S(\d{1,2})E(\d{1,3})(?:\s*[-–—]\s*E?(\d{1,3}))?(?!\d)""",
    )
    private val byX = Regex(
        """(?i)(?<![0-9A-Za-z])(\d{1,2})x(\d{1,3})(?:\s*[-–—]\s*(?:(\d{1,2})x)?(\d{1,3}))?(?!\d)""",
    )
    private val seasonWord = Regex(
        """(?iu)(?<![0-9A-Za-z])(?:сезоны|сезон|seasons|season)[ ._:\\-]*(\d{1,2})(?:\s*[-–—]\s*(\d{1,2}))?""",
    )
    private val episodeWord = Regex(
        """(?iu)(?<![0-9A-Za-z])(?:серии|серия|episodes|episode|ep\.?)[ ._:\\-]*(\d{1,3})(?:\s*[-–—]\s*(\d{1,3}))?""",
    )
    private val seasonFolder = Regex(
        """(?i)(?<![0-9A-Za-z])S(\d{1,2})(?![\dEe])""",
    )
    private val episodeToken = Regex(
        """(?i)(?<![0-9A-Za-z])E(\d{1,3})(?!\d)""",
    )

    fun parse(files: List<SeriesPackFile>): List<SeriesSeason> {
        val videos = files.filter { keepVideo(it.path) }
        if (videos.isEmpty()) return emptyList()
        val marked = videos.map { it to markOf(it.path) }
        if (videos.size == 1 && marked[0].second.episode == null) return emptyList()
        val groups = mutableMapOf<Int?, MutableList<SeriesEpisode>>()
        for ((file, mark) in marked) {
            groups.getOrPut(mark.season) { mutableListOf() }.add(
                SeriesEpisode(
                    season = mark.season,
                    episode = mark.episode,
                    episodeEnd = mark.episodeEnd,
                    fileIndex = file.fileIndex,
                    path = file.path,
                    sizeBytes = file.sizeBytes,
                ),
            )
        }
        return groups
            .map { (season, episodes) -> SeriesSeason(season, episodes.sortedWith(episodeOrder)) }
            .sortedWith(seasonOrder)
    }

    fun fromSelected(file: SelectedTorrentFile): SeriesPackFile =
        SeriesPackFile(file.index, file.path, file.size)

    private fun keepVideo(path: String): Boolean {
        if (TorrentFileSelector.isSamplePath(path)) return false
        return TorrentFileSelector.isVideoPath(path)
    }

    private fun markOf(path: String): Mark {
        val segments = path.split('/', '\\').filter { it.isNotEmpty() }
        var season: Int? = null
        var episode: Int? = null
        var episodeEnd: Int? = null
        for (index in segments.indices.reversed()) {
            val found = readSegment(segments[index])
            if (season == null && found.season != null) season = found.season
            if (episode == null && found.episode != null) {
                episode = found.episode
                episodeEnd = found.episodeEnd
            }
        }
        return Mark(season, episode, episodeEnd)
    }

    private fun readSegment(segment: String): Mark {
        seasonAndEpisode.find(segment)?.let { match ->
            val episode = match.groupValues[2].toInt()
            return Mark(
                match.groupValues[1].toInt(),
                episode,
                rangeEnd(episode, match.groups[3]?.value),
            )
        }
        byX.find(segment)?.let { match ->
            val season = match.groupValues[1].toInt()
            val episode = match.groupValues[2].toInt()
            val endSeason = match.groups[3]?.value?.toIntOrNull()
            val end = if (endSeason != null && endSeason != season) {
                null
            } else {
                rangeEnd(episode, match.groups[4]?.value)
            }
            return Mark(season, episode, end)
        }
        val seasonHit = seasonWord.find(segment)
        val episodeHit = episodeWord.find(segment)
        var season: Int? = null
        var seasonIsRange = false
        if (seasonHit != null) {
            val start = seasonHit.groupValues[1].toInt()
            val end = seasonHit.groups[2]?.value?.toIntOrNull()
            if (end != null && end != start) {
                seasonIsRange = true
            } else {
                season = start
            }
        }
        var episode: Int? = null
        var episodeEnd: Int? = null
        if (episodeHit != null) {
            episode = episodeHit.groupValues[1].toInt()
            episodeEnd = rangeEnd(episode, episodeHit.groups[2]?.value)
        }
        if (season == null && !seasonIsRange) {
            seasonFolder.find(segment)?.let { season = it.groupValues[1].toInt() }
        }
        if (episode == null) {
            episodeToken.find(segment)?.let { episode = it.groupValues[1].toInt() }
        }
        return Mark(season, episode, episodeEnd)
    }

    private fun rangeEnd(episode: Int, raw: String?): Int? {
        val end = raw?.toIntOrNull() ?: return null
        return end.takeIf { it > episode }
    }

    private val episodeOrder = compareBy<SeriesEpisode>(
        { it.episode == null },
        { it.episode ?: Int.MAX_VALUE },
        { it.episodeEnd ?: it.episode ?: Int.MAX_VALUE },
        { it.path },
        { it.fileIndex },
    )

    private val seasonOrder = compareBy<SeriesSeason>(
        { it.season == null },
        { it.season ?: Int.MAX_VALUE },
    )

    private data class Mark(
        val season: Int?,
        val episode: Int?,
        val episodeEnd: Int?,
    )
}
