package org.tvtorrentplayer.tv.ui.details

import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.download.DownloadId
import org.tvtorrentplayer.tv.download.ReleaseTransfers
import org.tvtorrentplayer.tv.download.SaveTarget
import org.tvtorrentplayer.tv.download.TransferFailure
import org.tvtorrentplayer.tv.download.TransferMeter
import org.tvtorrentplayer.tv.download.TransferProgress
import org.tvtorrentplayer.tv.download.TransferPhase
import org.tvtorrentplayer.tv.download.TransferSnapshot
import org.tvtorrentplayer.tv.download.TransferStart
import org.tvtorrentplayer.tv.download.TransferWork

internal class DetailsTransferPanel(
    private val root: View,
    private val app: TvApplication,
    private val transfers: ReleaseTransfers,
    private val owner: LifecycleOwner,
) {
    private val download = root.findViewById<Button>(R.id.details_download)
    private val delete = root.findViewById<Button>(R.id.details_delete)
    private val bookmark = root.findViewById<Button>(R.id.details_bookmark)
    private val spinner = root.findViewById<View>(R.id.details_transfer_busy)
    private val status = root.findViewById<TextView>(R.id.details_download_status)
    private val episodes = root.findViewById<LinearLayout>(R.id.details_episodes)
    private val meter = TransferMeter()
    private var url = ""
    private var page: SeriesPage? = null
    private var expectsEpisodes = false
    private var snapshot: TransferSnapshot? = null
    private val errors = mutableMapOf<Int, Int>()
    private var notice: Int? = null
    private var revision = 0

    private var pinned: DownloadId? = null
    val hash: String? get() = pinned?.hash ?: app.localLibrary.savedHash(url) ?: page?.metadata?.infoHash ?: snapshot?.infoHash

    init {
        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {

                app.transferQueue.pending.collectLatest { jobs ->
                    render()
                    while (true) {
                        val selected = hash
                        val token = revision

                        if (selected != null && jobs.none { it.url == url && it.deleting }) {
                            try {
                                val stats = transfers.snapshot(selected, meter, pinned)
                                if (token == revision && selected == hash) {
                                    snapshot = stats
                                    render()
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                if (token == revision) {
                                    status.setText(R.string.transfer_failed)
                                    status.visibility = View.VISIBLE
                                }
                            }
                        }
                        delay(if (app.storageChoice == "home_node") 3000L else 1000L)
                    }
                }
            }
        }
    }

    fun select(releaseUrl: String, series: Boolean, pinned: DownloadId? = null) {
        url = releaseUrl
        this.pinned = pinned
        expectsEpisodes = series
        page = null
        revision++
        snapshot = null
        notice = null
        errors.clear()
        render()
    }

    fun bind(current: SeriesPage?) {
        if (current != null && current.releaseUrl != url) return

        if (pinned == null && current?.metadata?.infoHash != page?.metadata?.infoHash) {
            revision++
            snapshot = null
        }
        page = current
        if (current != null) expectsEpisodes = current.seasons.isNotEmpty()
        render()
    }

    private fun saved(): Set<Int> {
        val local = if (pinned?.node != null) emptySet() else hash?.let(app.localLibrary::savedIndexes).orEmpty()
        return local.ifEmpty { snapshot?.takeIf { it.target == SaveTarget.HOME_NODE }?.files?.keys.orEmpty() }
    }

    fun submit(work: TransferWork, action: suspend () -> TransferStart): Boolean {
        if (work.url != url) return false
        val saved = saved()
        if (!work.deleting && work.indexes?.all { it in saved } == true) return false
        val result = app.transferQueue.submit(work, action) ?: return false
        notice = null
        errors.keys.removeAll(work::covers)
        revision++
        render()
        owner.lifecycleScope.launch { finished(work, result.await()) }
        return true
    }

    private fun finished(work: TransferWork, result: TransferStart) {
        if (work.url != url) return
        revision++

        val failure = result.failure
        val previous = snapshot
        if (failure == null && result.nodeSnapshot != null) {
            snapshot = result.nodeSnapshot
        } else if (failure == null && work.deleting && previous?.target == SaveTarget.HOME_NODE) {
            val kept = previous.files.filterKeys { !work.covers(it) }
            snapshot = if (kept.isEmpty()) null else previous.copy(files = kept,
                total = TransferProgress(TransferPhase.PREPARING))
        } else if (saved().isEmpty()) {
            snapshot = null
        }
        notice = when {
            failure != null -> TransferUi.failure(failure, work.deleting, false)
            work.deleting -> R.string.transfer_deleted
            result.usingFreeSpace -> R.string.details_download_using_space
            else -> R.string.details_download_started
        }
        if (failure != null || result.usingFreeSpace) {
            val indexes = work.indexes ?: page?.seasons?.flatMap { season -> season.episodes.map { it.fileIndex } }.orEmpty()
            val held = saved()
            for (index in indexes) {
                if (!work.deleting && index in held) continue
                errors[index] = TransferUi.failure(failure ?: TransferFailure.SPACE, work.deleting, true)
            }
        }
        render()
    }

    private fun render() {
        if (url.isEmpty()) return
        val res = root.resources
        val active = app.transferQueue.pending.value.filter { it.url == url }
        val held = saved()
        val series = expectsEpisodes || page?.seasons?.isNotEmpty() == true
        val wholeBusy = active.any { it.indexes == null }
        val latest = snapshot?.takeIf { it.files.keys == held }
        val rows = mutableMapOf<Int, EpisodeTransferUi>()
        var remaining = false
        if (series) {
            for (season in page?.seasons.orEmpty()) for (episode in season.episodes) {
                val index = episode.fileIndex
                if (index !in held) remaining = true
                val work = active.firstOrNull { it.covers(index) && (it.deleting || index !in held) }
                val progress = if (index !in held) null else snapshot?.files?.get(index) ?: TransferProgress(
                    if (held.size > 1 && snapshot != null) TransferPhase.QUEUED else TransferPhase.PREPARING,
                )
                if (work != null || progress != null || index in errors) {
                    rows[index] = TransferUi.row(res, progress, work?.deleting, errors[index])
                }
            }
            EpisodeListView.updateTransfers(episodes, rows)
        }
        val complete = latest?.total?.phase == TransferPhase.SAVED || latest?.total?.phase == TransferPhase.BUFFERED
        val canDownload = active.isEmpty() && (held.isEmpty() || (remaining && complete))
        val canDelete = !series && held.isNotEmpty() && active.isEmpty()
        if ((!canDownload && download.hasFocus()) || (!canDelete && delete.hasFocus())) bookmark.requestFocus()
        download.visibility = if (canDownload) View.VISIBLE else View.GONE
        delete.visibility = if (canDelete) View.VISIBLE else View.GONE
        spinner.visibility = if (wholeBusy) View.VISIBLE else View.GONE
        val label = res.getString(if (held.isNotEmpty() && remaining) R.string.transfer_remainder else R.string.details_download)
        if (download.text != label) {
            download.text = label
            download.contentDescription = label
        }
        bookmark.nextFocusRightId = when {
            canDownload -> download.id
            canDelete -> delete.id
            else -> bookmark.id
        }
        download.nextFocusRightId = download.id
        delete.nextFocusLeftId = bookmark.id
        val message = when {
            active.isNotEmpty() -> res.getString(if (active.last().deleting) R.string.transfer_deleting else R.string.transfer_preparing)
            notice == R.string.transfer_delete_failed || (errors.isNotEmpty() && notice != null) -> notice?.let { res.getString(it) }
            latest != null -> TransferUi.summary(res, latest)
            notice != null -> res.getString(checkNotNull(notice))
            held.isNotEmpty() -> res.getString(R.string.transfer_preparing)
            else -> null
        }
        if (status.text != message) status.text = message
        status.visibility = if (message == null) View.GONE else View.VISIBLE
    }
}
