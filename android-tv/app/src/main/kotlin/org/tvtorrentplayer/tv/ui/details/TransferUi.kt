package org.tvtorrentplayer.tv.ui.details

import android.content.res.Resources
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.download.SaveTarget
import org.tvtorrentplayer.tv.download.TransferFailure
import org.tvtorrentplayer.tv.download.TransferPhase
import org.tvtorrentplayer.tv.download.TransferProgress
import org.tvtorrentplayer.tv.download.TransferSnapshot

internal enum class TransferAction { DOWNLOAD, BUSY, DELETE }

internal data class EpisodeTransferUi(
    val action: TransferAction,
    val text: String,
    val color: Int,
    val percent: Int? = null,
    val complete: Boolean = false,
)

internal object TransferUi {
    fun action(saved: Boolean, busy: Boolean) = when {
        busy -> TransferAction.BUSY
        saved -> TransferAction.DELETE
        else -> TransferAction.DOWNLOAD
    }

    fun canAddRemaining(actions: List<EpisodeTransferUi?>): Boolean =
        actions.any { it == null || it.action == TransferAction.DOWNLOAD } &&
            actions.all { it == null || it.action == TransferAction.DOWNLOAD || it.complete }

    fun failure(reason: TransferFailure, deleting: Boolean, compact: Boolean): Int = when {
        reason == TransferFailure.USB_MISSING -> if (compact) R.string.transfer_offline else R.string.storage_missing
        deleting -> if (compact) R.string.transfer_delete_error else R.string.transfer_delete_failed
        reason == TransferFailure.USB_SPACE -> if (compact) R.string.transfer_space_short else R.string.storage_usb_space
        reason == TransferFailure.SPACE -> if (compact) R.string.transfer_space_short else R.string.details_download_space
        reason == TransferFailure.LARGE_FILE -> if (compact) R.string.transfer_large_short else R.string.storage_large
        else -> if (compact) R.string.transfer_failed else R.string.details_download_failed
    }

    fun row(res: Resources, stats: TransferProgress?, deleting: Boolean?, error: Int?): EpisodeTransferUi {
        val action = action(stats != null, deleting != null)
        if (deleting != null) {
            return EpisodeTransferUi(action, res.getString(if (deleting) R.string.transfer_deleting else R.string.transfer_starting),
                R.color.tv_transfer)
        }
        if (error != null) return EpisodeTransferUi(action, res.getString(error), R.color.tv_danger)
        if (stats == null) return EpisodeTransferUi(action, "", R.color.tv_transfer)
        val color = when (stats.phase) {
            TransferPhase.SAVED, TransferPhase.BUFFERED -> R.color.tv_ok
            TransferPhase.FAILED, TransferPhase.MISSING -> R.color.tv_danger
            TransferPhase.PAUSED, TransferPhase.NO_SOURCES, TransferPhase.DELETE_PENDING -> R.color.tv_warning
            else -> R.color.tv_transfer
        }
        return EpisodeTransferUi(action, label(res, stats, true), color,
            stats.percent.takeIf { it > 0 && stats.phase != TransferPhase.CHECKING },
            complete = stats.phase == TransferPhase.SAVED || stats.phase == TransferPhase.BUFFERED)
    }

    fun summary(res: Resources, snapshot: TransferSnapshot): String {
        val device = if (snapshot.mixedStorage) res.getString(R.string.short_tv) + " + USB" else when (snapshot.target) {
            SaveTarget.TV -> res.getString(R.string.short_tv)
            SaveTarget.USB -> "USB"
            SaveTarget.HOME_NODE -> res.getString(R.string.settings_storage_home)
        }
        val stats = snapshot.total
        return if (stats.phase == TransferPhase.MISSING) res.getString(R.string.storage_missing)
            else res.getString(R.string.transfer_device, device, label(res, stats, false))
    }

    private fun label(res: Resources, stats: TransferProgress, compact: Boolean): String = with(res) {
        val pct = stats.percent
        when (stats.phase) {
            TransferPhase.PREPARING -> getString(if (compact) R.string.transfer_starting else R.string.transfer_preparing)
            TransferPhase.CHECKING -> getString(if (compact) R.string.transfer_verifying else R.string.transfer_checking, pct)
            TransferPhase.QUEUED -> getString(R.string.transfer_queued, pct)
            TransferPhase.PAUSED -> if (pct < 0) getString(R.string.transfer_stopped_short)
                else getString(R.string.transfer_stopped, pct)
            TransferPhase.CONNECTING -> getString(R.string.transfer_connecting, pct)
            TransferPhase.NO_SOURCES -> getString(R.string.transfer_no_sources, pct)
            TransferPhase.WAITING -> getString(R.string.transfer_waiting, pct)
            TransferPhase.BUFFERED -> getString(if (compact) R.string.transfer_buffered else R.string.transfer_buffer_ready)
            TransferPhase.SAVING -> getString(R.string.transfer_saving)
            TransferPhase.SAVED -> when {
                compact -> getString(R.string.transfer_saved)
                stats.upload < 0 -> getString(R.string.downloads_seeding)
                else -> getString(R.string.transfer_seeding, stats.upload / 1024)
            }
            TransferPhase.FAILED -> getString(R.string.transfer_failed)
            TransferPhase.MISSING -> getString(R.string.transfer_offline)
            TransferPhase.DELETE_PENDING -> getString(if (compact) R.string.transfer_delete_error else R.string.downloads_retry)
            TransferPhase.DOWNLOADING -> when {
                pct < 0 -> getString(R.string.transfer_node_active)
                stats.rate == 0L -> getString(R.string.transfer_node_progress, pct)
                !compact -> getString(if (stats.partial) R.string.transfer_partial else R.string.transfer_progress,
                    pct, (stats.rate / 1024).coerceAtLeast(1L))
                else -> {
                    val speed = if (stats.rate >= 1024 * 1024) getString(R.string.transfer_mb, stats.rate / 1048576.0)
                        else getString(R.string.transfer_kb, (stats.rate / 1024).coerceAtLeast(1L))
                    if (stats.partial) getString(R.string.transfer_row_buffer, pct, speed)
                    else getString(R.string.transfer_row, speed, 100 - pct)
                }
            }
        }
    }
}
