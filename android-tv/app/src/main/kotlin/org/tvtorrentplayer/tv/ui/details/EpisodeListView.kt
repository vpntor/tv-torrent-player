package org.tvtorrentplayer.tv.ui.details

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.search.SeriesEpisode
import org.tvtorrentplayer.tv.search.SeriesSeason
import org.tvtorrentplayer.tv.series.EpisodeRowProgress
import org.tvtorrentplayer.tv.series.EpisodeRowText
import org.tvtorrentplayer.tv.series.WatchPoint

object EpisodeListView {
    fun show(
        container: LinearLayout,
        seasons: List<SeriesSeason>,
        seasonDownloads: Boolean,
        seasonLabel: (Int) -> String,
        extrasLabel: String,
        onPlay: (SeriesEpisode) -> Unit,
        onDownloadEpisode: (SeriesEpisode) -> Unit,
        onDeleteEpisode: (SeriesEpisode) -> Unit,
        onDownloadSeason: (Int) -> Unit,
        onRestart: (SeriesEpisode) -> Unit = {},
        progress: Map<Int, WatchPoint> = emptyMap(),
        selectFileIndex: Int? = null,
    ): View? {
        container.removeAllViews()
        val inflater = LayoutInflater.from(container.context)
        var first: View? = null
        var selected: View? = null
        for (season in seasons) {
            if (season.episodes.isEmpty()) continue
            val header = inflater.inflate(R.layout.item_season_header, container, false)
            val title = header.findViewById<TextView>(R.id.season_title)
            val number = season.season
            title.text = if (number == null) extrasLabel else seasonLabel(number)
            val download = header.findViewById<ImageButton>(R.id.season_download)
            mark(download, R.id.season_download)
            if (seasonDownloads && number != null) {
                header.setTag(R.id.season_download, season.episodes.map { it.fileIndex }.toIntArray())
                download.visibility = View.VISIBLE
                download.setOnClickListener { onDownloadSeason(number) }
            }
            container.addView(header)
            for (episode in season.episodes) {
                val row = inflater.inflate(R.layout.item_episode_row, container, false)
                val label = row.findViewById<TextView>(R.id.episode_title)
                label.text = EpisodeRowText.title(
                    episode.season,
                    episode.episode,
                    episode.episodeEnd,
                    episode.path,
                )
                val play = row.findViewById<View>(R.id.episode_play)
                mark(play, R.id.episode_play)
                play.setOnClickListener { onPlay(episode) }
                row.tag = episode.fileIndex
                val point = progress[episode.fileIndex]
                val restart = row.findViewById<ImageButton>(R.id.episode_restart)
                mark(restart, R.id.episode_restart)
                restart.setOnClickListener { onRestart(episode) }
                val episodeDownload = row.findViewById<ImageButton>(R.id.episode_download)
                mark(episodeDownload, R.id.episode_download)
                episodeDownload.setOnClickListener { onDownloadEpisode(episode) }
                val delete = row.findViewById<ImageButton>(R.id.episode_delete)
                mark(delete, R.id.episode_delete)
                delete.setOnClickListener { onDeleteEpisode(episode) }
                bindProgress(row, point)
                bindRestart(row, point)
                container.addView(row)
                if (first == null) first = play
                if (selectFileIndex != null && episode.fileIndex == selectFileIndex) selected = play
            }
        }
        container.visibility = if (container.childCount == 0) View.GONE else View.VISIBLE
        wire(container)
        return if (selectFileIndex != null) selected else first
    }

    internal fun updateTransfers(container: LinearLayout, states: Map<Int, EpisodeTransferUi>) {
        var rewire = false
        for (index in 0 until container.childCount) {
            val row = container.getChildAt(index)
            val fileIndex = row.tag as? Int
            if (fileIndex == null) {
                val files = row.getTag(R.id.season_download) as? IntArray ?: continue
                val button = findMarked(row, R.id.season_download) ?: continue
                val actions = files.map { states[it] }
                val show = TransferUi.canAddRemaining(actions)
                if (!show && button.hasFocus()) {
                    findMarked(container.getChildAt(index + 1), R.id.episode_play)?.requestFocus()
                }
                val visibility = if (show) View.VISIBLE else View.INVISIBLE
                if (button.visibility != visibility) rewire = true
                button.visibility = visibility
                button.contentDescription = row.resources.getString(
                    if (actions.any { it?.complete == true }) R.string.transfer_season_remainder else R.string.details_season_download)
                continue
            }
            val previous = row.getTag(R.id.episode_transfer_status) as? EpisodeTransferUi
            val state = states[fileIndex]
            if (previous == state) continue
            row.setTag(R.id.episode_transfer_status, state)
            val label = row.findViewById<TextView>(R.id.episode_transfer_status)
            label.text = state?.text
            label.visibility = if (state == null) View.GONE else View.VISIBLE
            if (state != null) label.setTextColor(row.context.getColor(state.color))
            val line = row.findViewById<ProgressBar>(R.id.episode_transfer_progress)
            line.visibility = if (state?.percent == null) View.GONE else View.VISIBLE
            line.progress = state?.percent ?: 0
            val action = state?.action ?: TransferAction.DOWNLOAD
            if (action == (previous?.action ?: TransferAction.DOWNLOAD)) continue
            val download = findMarked(row, R.id.episode_download) ?: continue
            val delete = findMarked(row, R.id.episode_delete) ?: continue

            if (download.hasFocus() || delete.hasFocus()) findMarked(row, R.id.episode_play)?.requestFocus()
            download.visibility = if (action == TransferAction.DOWNLOAD) View.VISIBLE else View.GONE
            delete.visibility = if (action == TransferAction.DELETE) View.VISIBLE else View.GONE
            row.findViewById<View>(R.id.episode_transfer_busy).visibility =
                if (action == TransferAction.BUSY) View.VISIBLE else View.GONE
            rewire = true
        }
        if (rewire) wire(container)
    }

    fun focusedFileIndex(container: ViewGroup): Int? {
        var current: View? = container.findFocus() ?: return null
        while (current != null && current !== container) {
            val tag = current.tag
            if (tag is Int) return tag
            current = current.parent as? View
        }
        return null
    }

    fun updateProgress(container: LinearLayout, progress: Map<Int, WatchPoint>) {
        for (index in 0 until container.childCount) {
            val row = container.getChildAt(index)
            val fileIndex = row.tag as? Int ?: continue
            val point = progress[fileIndex]
            bindProgress(row, point)
            bindRestart(row, point)
        }
        wire(container)
    }

    fun attachAbove(container: LinearLayout, aboveId: Int) {
        container.setTag(R.id.details_episodes, aboveId)
        wire(container)
    }

    fun isEpisodePlay(view: View): Boolean =
        view.getTag(R.id.episode_play) == true || view.id == R.id.episode_play

    private fun bindRestart(row: View, point: WatchPoint?) {
        val restart = findMarked(row, R.id.episode_restart) as? ImageButton ?: return
        val show = DetailsWatchUi.showRestart(point?.positionMs)
        restart.visibility = if (show) View.VISIBLE else View.GONE
        restart.isFocusable = show
        restart.isFocusedByDefault = false
    }

    private fun bindProgress(row: View, point: WatchPoint?) {
        val ui = DetailsWatchUi.bar(point)
        val bar = row.findViewById<ProgressBar>(R.id.episode_progress)
        val lineShown = ui.barPermille > 0
        if (lineShown) {
            bar.visibility = View.VISIBLE
            bar.max = EpisodeRowProgress.BAR_MAX
            bar.progress = ui.barPermille
        } else if (EpisodeRowMeasure.reservesProgressSlot(lineShown = false)) {
            bar.visibility = View.INVISIBLE
        } else {
            bar.visibility = View.GONE
        }
        row.findViewById<ImageView>(R.id.episode_watched).visibility =
            if (ui.showCheck) View.VISIBLE else View.GONE
    }

    private class EpisodeControls(
        val play: View,
        val playAgain: View,
        val download: View,
        val delete: View,
        val playAgainShown: Boolean,
        val seasonDownload: View?,
    )

    private fun wire(container: LinearLayout) {
        val aboveId = (container.getTag(R.id.details_episodes) as? Int) ?: R.id.details_bookmark
        val rows = collect(container)
        for (row in rows) {
            uniqueFocusId(row.play)
            uniqueFocusId(row.playAgain)
            uniqueFocusId(row.download)
            uniqueFocusId(row.delete)
            row.seasonDownload?.let { uniqueFocusId(it) }
            val episodeRow = row.play.parent as? View
            if (episodeRow != null) {
                pinHeight(episodeRow, listOf(row.play, row.playAgain, row.download, row.delete))
            }
        }
        val count = rows.size
        for (index in rows.indices) {
            val row = rows[index]
            val playAgain = row.playAgainShown
            val seasonAbove = row.seasonDownload != null
            bindFocus(row.play, index, EpisodeListFocus.Column.Play, rows, count, aboveId, playAgain, seasonAbove)
            bindFocus(row.playAgain, index, EpisodeListFocus.Column.PlayAgain, rows, count, aboveId, playAgain, seasonAbove)
            bindFocus(row.download, index, EpisodeListFocus.Column.Download, rows, count, aboveId, playAgain, seasonAbove)
            bindFocus(row.delete, index, EpisodeListFocus.Column.Delete, rows, count, aboveId, playAgain, seasonAbove)
            val season = row.seasonDownload
            if (season != null) {
                bindFocus(
                    season,
                    index,
                    EpisodeListFocus.Column.SeasonDownload,
                    rows,
                    count,
                    aboveId,
                    playAgain = false,
                    seasonDownloadAbove = false,
                )
            }
        }
    }

    private fun bindFocus(
        button: View,
        index: Int,
        column: EpisodeListFocus.Column,
        rows: List<EpisodeControls>,
        count: Int,
        aboveId: Int,
        playAgain: Boolean,
        seasonDownloadAbove: Boolean,
    ) {
        val place = EpisodeListFocus.Place(index, column)
        button.nextFocusUpId = targetId(
            EpisodeListFocus.after(place, count, playAgain, EpisodeListFocus.Key.Up, seasonDownloadAbove),
            rows,
            aboveId,
        )
        button.nextFocusDownId = targetId(
            EpisodeListFocus.after(place, count, playAgain, EpisodeListFocus.Key.Down, seasonDownloadAbove),
            rows,
            aboveId,
        )
        button.nextFocusLeftId = targetId(
            EpisodeListFocus.after(place, count, playAgain, EpisodeListFocus.Key.Left, seasonDownloadAbove),
            rows,
            aboveId,
        )
        button.nextFocusRightId = targetId(
            EpisodeListFocus.after(place, count, playAgain, EpisodeListFocus.Key.Right, seasonDownloadAbove),
            rows,
            aboveId,
        )
    }

    private fun targetId(place: EpisodeListFocus.Place?, rows: List<EpisodeControls>, aboveId: Int): Int {
        if (place == null) return View.NO_ID
        if (place.episodeIndex < 0) return aboveId
        val row = rows.getOrNull(place.episodeIndex) ?: return View.NO_ID
        return when (place.column) {
            EpisodeListFocus.Column.Play -> row.play.id
            EpisodeListFocus.Column.PlayAgain -> row.playAgain.id
            EpisodeListFocus.Column.Download, EpisodeListFocus.Column.Delete -> when {
                row.download.visibility == View.VISIBLE -> row.download.id
                row.delete.visibility == View.VISIBLE -> row.delete.id
                else -> row.play.id
            }
            EpisodeListFocus.Column.SeasonDownload -> row.seasonDownload?.id ?: row.play.id
        }
    }

    private fun collect(container: LinearLayout): List<EpisodeControls> {
        val rows = mutableListOf<EpisodeControls>()
        var pendingSeason: View? = null
        for (index in 0 until container.childCount) {
            val child = container.getChildAt(index)
            val play = findMarked(child, R.id.episode_play)
            if (play == null) {
                val seasonButton = findMarked(child, R.id.season_download)
                pendingSeason = seasonButton?.takeIf { it.visibility == View.VISIBLE }
                continue
            }
            val playAgain = findMarked(child, R.id.episode_restart) ?: continue
            val download = findMarked(child, R.id.episode_download) ?: continue
            val delete = findMarked(child, R.id.episode_delete) ?: continue
            rows.add(
                EpisodeControls(
                    play = play,
                    playAgain = playAgain,
                    download = download,
                    delete = delete,
                    playAgainShown = playAgain.visibility == View.VISIBLE && playAgain.isFocusable,
                    seasonDownload = pendingSeason,
                ),
            )
            pendingSeason = null
        }
        return rows
    }

    private fun pinHeight(row: View, buttons: List<View>) {
        val px = (
            EpisodeRowMeasure.rowHeightDp(progressLineShown = true) *
                row.resources.displayMetrics.density
            ).toInt()
        row.minimumHeight = px
        for (button in buttons) button.minimumHeight = px
    }

    private fun uniqueFocusId(view: View) {
        if (view.id == View.NO_ID || SHARED_FOCUS_IDS.contains(view.id)) view.id = View.generateViewId()
    }

    private fun mark(view: View, role: Int) {
        view.setTag(role, true)
    }

    private fun findMarked(root: View, role: Int): View? {
        if (root.getTag(role) == true) return root
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                findMarked(root.getChildAt(index), role)?.let { return it }
            }
        }
        return null
    }

    private val SHARED_FOCUS_IDS = intArrayOf(
        R.id.episode_play,
        R.id.episode_restart,
        R.id.episode_download,
        R.id.episode_delete,
        R.id.season_download,
    )
}
