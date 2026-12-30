package org.tvtorrentplayer.tv.ui.home

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.leanback.widget.Presenter
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.ui.PosterBinding
import org.tvtorrentplayer.tv.ui.details.ReleaseDetailsModel
import org.tvtorrentplayer.tv.ui.details.TitlePage
import org.tvtorrentplayer.tv.data.continuewatching.ContinueWatchingCard

class ContinueWatchingCardPresenter : Presenter() {

    override fun onCreateViewHolder(parent: ViewGroup): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_media_card, parent, false)
        view.findViewById<ImageView>(R.id.card_poster).clipToOutline = true
        view.findViewById<View>(R.id.card_scrim).clipToOutline = true
        return ViewHolder(view)
    }

    override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
        val cw = item as ContinueWatchingCard
        val root = viewHolder.view
        val poster = root.findViewById<ImageView>(R.id.card_poster)
        val mark = root.findViewById<TextView>(R.id.card_mark)
        val title = root.findViewById<TextView>(R.id.card_title)
        val meta = root.findViewById<TextView>(R.id.card_meta)
        val badge = root.findViewById<TextView>(R.id.card_badge)
        val progress = root.findViewById<ProgressBar>(R.id.card_progress)
        root.findViewById<TextView>(R.id.card_count).visibility = View.GONE

        val couchTitle = ReleaseDetailsModel.couchTitle(cw.entry.display_title)
        title.text = CwTitlePercent.line(
            ContinueWatchingTitle.line(cw.entry.display_title),
            cw.progressPercent,
        )
        val progressLine = cw.progressLine
        meta.text = when {
            progressLine != null -> root.context.getString(R.string.cw_card_progress, progressLine)
            else -> root.context.getString(R.string.cw_card_details)
        }
        val episodeLabel = runCatching {
            TvApplication.from(root.context).episodeProgress.continueLabel(cw.entry.release_url)
        }.getOrNull()
        if (episodeLabel.isNullOrBlank()) {
            badge.visibility = android.view.View.GONE
        } else {
            badge.visibility = android.view.View.VISIBLE
            badge.text = episodeLabel
        }
        val pct = cw.progressPercent
        if (pct != null && pct in 0..100) {
            progress.visibility = android.view.View.VISIBLE
            progress.progress = pct
        } else {
            progress.visibility = android.view.View.GONE
        }

        PosterBinding.bind(poster, mark, couchTitle, cw.entry.release_url, cw.entry.poster_url) {
            TitlePage.from(cw.entry).members.map { it.url }
        }
    }

    override fun onUnbindViewHolder(viewHolder: ViewHolder) {
        PosterBinding.clear(viewHolder.view.findViewById(R.id.card_poster))
    }
}
