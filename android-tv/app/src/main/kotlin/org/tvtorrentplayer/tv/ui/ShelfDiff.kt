package org.tvtorrentplayer.tv.ui

import androidx.leanback.widget.DiffCallback
import androidx.leanback.widget.ListRow

internal object ShelfDiff : DiffCallback<ListRow>() {
    override fun areItemsTheSame(old: ListRow, new: ListRow) = old.adapter === new.adapter
    override fun areContentsTheSame(old: ListRow, new: ListRow) =
        old.headerItem?.id == new.headerItem?.id && old.headerItem?.name == new.headerItem?.name
}
