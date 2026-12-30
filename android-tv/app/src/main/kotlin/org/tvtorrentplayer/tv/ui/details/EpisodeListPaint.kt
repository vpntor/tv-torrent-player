package org.tvtorrentplayer.tv.ui.details

import org.tvtorrentplayer.tv.search.SeriesSeason
import org.tvtorrentplayer.tv.series.EpisodeSlot
import org.tvtorrentplayer.tv.series.EpisodeWatchProgress
import org.tvtorrentplayer.tv.series.SeriesCatalog
import org.tvtorrentplayer.tv.series.WatchPoint

object EpisodeListPaint {

    enum class Surface {
        List,
        Loading,
    }

    data class Open(
        val surface: Surface,
        val refreshInBackground: Boolean,
    )

    enum class Refresh {

        Keep,

        Replace,

        Failed,
    }

    fun onOpen(hasSavedList: Boolean): Open {
        if (hasSavedList) return Open(Surface.List, refreshInBackground = true)
        return Open(Surface.Loading, refreshInBackground = true)
    }

    fun afterRefresh(hasSavedList: Boolean, failed: Boolean, sameList: Boolean): Refresh {
        if (failed) return if (hasSavedList) Refresh.Keep else Refresh.Failed
        if (hasSavedList && sameList) return Refresh.Keep
        return Refresh.Replace
    }

    fun sameSeasons(saved: List<SeriesSeason>?, fresh: List<SeriesSeason>?): Boolean {
        if (saved == null || fresh == null) return false
        return saved == fresh
    }

    fun keptFileIndex(focused: Int?, fileIndexes: Set<Int>): Int? =
        focused?.takeIf { it in fileIndexes }

    fun continueFileIndex(seasons: List<SeriesSeason>, progress: Map<Int, WatchPoint>): Int? {
        val order = SeriesCatalog.episodesInOrder(seasons).map {
            EpisodeSlot(it.fileIndex, it.season, it.episode ?: 0)
        }
        return EpisodeWatchProgress.nextStart(order, progress)?.fileIndex
    }
}
