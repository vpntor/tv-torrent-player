package org.tvtorrentplayer.tv.ui.downloads

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.databinding.ItemDownloadBinding
import org.tvtorrentplayer.tv.download.TransferPhase
import org.tvtorrentplayer.tv.ui.PosterBinding
import org.tvtorrentplayer.tv.ui.details.ReleaseDetailsModel
import org.tvtorrentplayer.tv.ui.details.TransferUi

internal class DownloadsAdapter(
    private val open: (DownloadRow) -> Unit,
    private val remove: (DownloadRow) -> Unit,
) : ListAdapter<DownloadRow, DownloadsAdapter.Holder>(Diff) {
    class Holder(val binding: ItemDownloadBinding) : RecyclerView.ViewHolder(binding.root) {
        var poster: DownloadTitle? = null
    }

    override fun onCreateViewHolder(parent: ViewGroup, type: Int): Holder {
        val binding = ItemDownloadBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        binding.downloadPoster.clipToOutline = true
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) = with(holder.binding) {
        val row = getItem(position)
        val item = row.item
        val title = row.title
        val context = root.context
        val res = root.resources
        downloadOpen.setOnClickListener { if (!row.deleting) open(row) }
        downloadDelete.setOnClickListener { if (!row.deleting) remove(row) }
        downloadDelete.contentDescription = context.getString(R.string.downloads_delete_label, title.heading)
        downloadDelete.alpha = if (row.deleting) 0.45f else 1f
        downloadTitle.text = title.heading
        val count = item.status.files.size
        val meta = listOfNotNull(
            item.sizeBytes?.let {
                val size = ReleaseDetailsModel.sizeLabel(it)
                if (item.status.total.partial) res.getString(R.string.downloads_buffer, size) else size
            },
            title.edition.takeIf { it.isNotBlank() },
            if (count > 1) res.getQuantityString(R.plurals.downloads_files, count, count) else null,
        ).joinToString(" · ")
        downloadMeta.text = meta
        downloadMeta.isVisible = meta.isNotEmpty()
        val stats = item.status.total
        val ui = TransferUi.row(res, stats, if (row.deleting) true else null, null)
        downloadStatus.text = if (row.deleting) ui.text else TransferUi.summary(res, item.status)
        downloadStatus.setTextColor(context.getColor(ui.color))
        downloadProgress.isVisible = !row.deleting && !ui.complete && stats.percent in 1..100 &&
            stats.phase != TransferPhase.FAILED
        downloadProgress.progress = stats.percent
        if (holder.poster !== title) {
            holder.poster = title
            PosterBinding.bind(downloadPoster, downloadMark, title.heading, title.selected.url, title.page.posterUrl) {
                title.page.members.map { it.url }
            }
        }
    }

    override fun onViewRecycled(holder: Holder) {
        holder.poster = null
        PosterBinding.clear(holder.binding.downloadPoster)
    }

    private object Diff : DiffUtil.ItemCallback<DownloadRow>() {
        override fun areItemsTheSame(old: DownloadRow, new: DownloadRow) = old.item.id == new.item.id
        override fun areContentsTheSame(old: DownloadRow, new: DownloadRow) = old == new
    }
}
