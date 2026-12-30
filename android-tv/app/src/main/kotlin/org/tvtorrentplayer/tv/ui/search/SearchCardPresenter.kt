package org.tvtorrentplayer.tv.ui.search

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.leanback.widget.Presenter
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.search.SearchTile
import org.tvtorrentplayer.tv.ui.PosterBinding
import org.tvtorrentplayer.tv.ui.details.ReleaseDetailsModel

class SearchCardPresenter : Presenter() {

    override fun onCreateViewHolder(parent: ViewGroup): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_media_card, parent, false)

        view.findViewById<ImageView>(R.id.card_poster).clipToOutline = true
        view.findViewById<View>(R.id.card_scrim).clipToOutline = true
        return ViewHolder(view)
    }

    override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
        val tile = item as SearchTile
        val root = viewHolder.view
        val poster = root.findViewById<ImageView>(R.id.card_poster)
        val mark = root.findViewById<TextView>(R.id.card_mark)
        val titleView = root.findViewById<TextView>(R.id.card_title)
        val meta = root.findViewById<TextView>(R.id.card_meta)
        val badge = root.findViewById<TextView>(R.id.card_badge)
        val countView = root.findViewById<TextView>(R.id.card_count)
        val progress = root.findViewById<ProgressBar>(R.id.card_progress)
        progress.visibility = View.GONE

        val title = SearchCardText.titleLine(
            tile.displayTitle,
            tile.year,
            tile.members.firstOrNull()?.titleRaw,
        )
        titleView.text = title

        val playable = tile.members.firstOrNull()
        val facts = playable?.let { ReleaseDetailsModel.facts(it) }
        val lead = facts?.let { ReleaseDetailsModel.cardLead(it) }.orEmpty()
        val codecs = facts?.let { ReleaseDetailsModel.cardCodecs(it) }.orEmpty()
        val size = playable?.let { ReleaseDetailsModel.sizeLabel(it) }.orEmpty()
        meta.text = ReleaseDetailsModel.cardMetaLine(
            root.context.getString(R.string.search_card_seeders, tile.seeders),
            lead,
            codecs,
            size,
        )

        val releaseCount = ReleaseDetailsModel.releaseCountToShow(tile.members.size)
        if (releaseCount != null) {
            countView.visibility = View.VISIBLE
            countView.text = SeriesReleaseBadge.line(
                root.context.resources.getQuantityString(
                    R.plurals.release_count,
                    releaseCount,
                    releaseCount,
                ),
                tile.members.firstOrNull()?.titleRaw
                    ?.let { ReleaseDetailsModel.seriesChip(it) }
                    .orEmpty(),
            )
        } else {
            countView.visibility = View.GONE
        }

        val badgeText = when {
            tile.unsupportedCodec -> root.context.getString(R.string.badge_unsupported_codec)
            tile.risky -> root.context.getString(R.string.badge_risky, tile.seederFloor)
            tile.audioLanguagesUnknown -> root.context.getString(R.string.badge_audio_unknown)
            else -> null
        }
        if (badgeText != null) {
            badge.visibility = View.VISIBLE
            badge.text = badgeText
        } else {
            badge.visibility = View.GONE
        }

        PosterBinding.bind(poster, mark, title, playable?.url.orEmpty(), tile.posterUrl) {
            tile.members.map { it.url }
        }
    }

    override fun onUnbindViewHolder(viewHolder: ViewHolder) {
        PosterBinding.clear(viewHolder.view.findViewById(R.id.card_poster))
        viewHolder.view.findViewById<TextView>(R.id.card_count).visibility = View.GONE
    }
}
