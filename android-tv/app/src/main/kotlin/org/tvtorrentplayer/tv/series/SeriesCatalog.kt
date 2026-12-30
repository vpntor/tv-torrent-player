package org.tvtorrentplayer.tv.series

import org.tvtorrentplayer.tv.search.SeriesEpisode
import org.tvtorrentplayer.tv.search.SeriesPackFile
import org.tvtorrentplayer.tv.search.SeriesPackParser
import org.tvtorrentplayer.tv.search.SeriesSeason

object SeriesCatalog {
    fun seasons(files: List<TorrentFileMeta>): List<SeriesSeason> {
        val pack = files.map { SeriesPackFile(it.index, it.path, it.sizeBytes) }
        return SeriesPackParser.parse(pack)
    }

    fun episodesInOrder(seasons: List<SeriesSeason>): List<SeriesEpisode> =
        seasons.flatMap { it.episodes }

    fun moreThanOneSeason(seasons: List<SeriesSeason>): Boolean =
        seasons.mapNotNull { it.season }.distinct().size > 1
}
