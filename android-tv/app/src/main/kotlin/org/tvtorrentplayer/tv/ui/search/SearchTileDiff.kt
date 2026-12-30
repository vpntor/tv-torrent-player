package org.tvtorrentplayer.tv.ui.search

import androidx.leanback.widget.DiffCallback
import org.tvtorrentplayer.tv.search.SearchTile

internal object SearchTileDiff : DiffCallback<SearchTile>() {
    override fun areItemsTheSame(old: SearchTile, new: SearchTile) = old.id == new.id
    override fun areContentsTheSame(old: SearchTile, new: SearchTile) = old == new
}
