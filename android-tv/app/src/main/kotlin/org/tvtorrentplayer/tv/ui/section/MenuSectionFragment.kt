package org.tvtorrentplayer.tv.ui.section

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.leanback.app.VerticalGridSupportFragment
import androidx.leanback.widget.ArrayObjectAdapter
import androidx.leanback.widget.FocusHighlight
import androidx.leanback.widget.VerticalGridPresenter
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.rutracker.MenuSectionForum
import org.tvtorrentplayer.tv.search.NewFilmsResult
import org.tvtorrentplayer.tv.search.SearchTile
import org.tvtorrentplayer.tv.ui.details.TitlePage
import org.tvtorrentplayer.tv.ui.details.openTitlePage
import org.tvtorrentplayer.tv.ui.newfilms.NewFilmsGrid
import org.tvtorrentplayer.tv.ui.newfilms.NewFilmsHeading
import org.tvtorrentplayer.tv.ui.newfilms.NewFilmsPaint
import org.tvtorrentplayer.tv.ui.search.SearchCardPresenter
import org.tvtorrentplayer.tv.ui.search.SearchTileDiff

class MenuSectionFragment : VerticalGridSupportFragment() {

    private lateinit var cards: ArrayObjectAdapter
    private var statusView: TextView? = null
    private var landed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dm = resources.displayMetrics
        val sidebarDp = resources.getDimension(R.dimen.sidebar_width) / dm.density
        val contentDp = (dm.widthPixels / dm.density - sidebarDp).toInt()
        val grid = VerticalGridPresenter(FocusHighlight.ZOOM_FACTOR_NONE)
        grid.numberOfColumns = NewFilmsGrid.columns(contentDp)
        grid.shadowEnabled = false
        grid.enableChildRoundedCorners(false)
        setGridPresenter(grid)
        cards = ArrayObjectAdapter(SearchCardPresenter())
        adapter = cards
        title = sectionLabel()
        setOnItemViewClickedListener { _, item, _, _ ->
            val tile = item as? SearchTile ?: return@setOnItemViewClickedListener
            openTitlePage(TitlePage.from(tile))
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        showTitle(true)
        view.setBackgroundColor(requireContext().getColor(R.color.tv_bg))
        val status = TextView(requireContext()).apply {
            setPadding(48, 24, 48, 24)
            textSize = 18f
            setTextColor(requireContext().getColor(R.color.tv_text_secondary))
            visibility = View.GONE
        }
        (view as? ViewGroup)?.addView(
            status,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ),
        )
        statusView = status
        val app = TvApplication.from(requireContext())
        val section = section()
        val peeked = app.searchRepository.peekMenuSection(section)
        applyPaint(
            NewFilmsPaint.decide(
                hasCards = peeked != null,
                fetchedAtMs = peeked?.fetchedAtMs ?: 0L,
                nowMs = System.currentTimeMillis(),
            ),
            peeked,
        )
        viewLifecycleOwner.lifecycleScope.launch {
            val page = app.searchRepository.currentMenuSectionPage(section)
            if (!isAdded) return@launch
            val cached = page.cached
            val decision = NewFilmsPaint.decide(
                hasCards = cached != null,
                fetchedAtMs = cached?.fetchedAtMs ?: 0L,
                nowMs = System.currentTimeMillis(),
            )
            applyPaint(decision, cached)
            if (!decision.refreshInBackground) return@launch
            val fresh = app.searchRepository.refreshMenuSection(section)
            if (!isAdded) return@launch
            when (fresh) {
                is NewFilmsResult.Ready -> showReady(fresh)
                is NewFilmsResult.SectionMissing -> {
                    if (cards.size() == 0) showStatus(getString(R.string.menu_section_empty))
                }
                is NewFilmsResult.Failed -> {
                    if (cards.size() == 0) showStatus(getString(R.string.menu_section_failed))
                }
            }
        }
    }

    private fun applyPaint(decision: NewFilmsPaint.Decision, ready: NewFilmsResult.Ready?) {
        when (decision.surface) {
            NewFilmsPaint.Surface.Cards -> ready?.let { showReady(it) }
            NewFilmsPaint.Surface.Loading -> if (cards.size() == 0) {
                progressBarManager.show()
                statusView?.visibility = View.VISIBLE
                statusView?.text = getString(R.string.menu_section_loading)
            }
        }
    }

    private fun showReady(result: NewFilmsResult.Ready) {
        progressBarManager.hide()
        val name = sectionLabel()
        if (result.tiles.isEmpty()) {
            title = name
            cards.clear()
            showStatus(getString(R.string.menu_section_empty))
            return
        }
        title = NewFilmsHeading.line(name, result.tiles.size)
        statusView?.visibility = View.GONE
        cards.setItems(result.tiles, SearchTileDiff)
        land()
    }

    private fun land() {
        if (landed) return
        landed = true
        view?.post {
            if (!isAdded) return@post
            setSelectedPosition(0)
            view?.requestFocus()
        }
    }

    private fun showStatus(text: String) {
        progressBarManager.hide()
        statusView?.visibility = View.VISIBLE
        statusView?.text = text
    }

    fun section(): MenuSectionForum.Section {
        val key = arguments?.getString(ARG_SECTION).orEmpty()
        return MenuSectionForum.sectionForKey(key) ?: MenuSectionForum.Section.TV_SERIES
    }

    private fun sectionLabel(): String = getString(
        when (section()) {
            MenuSectionForum.Section.TV_SERIES -> R.string.tab_tv_series
            MenuSectionForum.Section.CARTOONS -> R.string.tab_cartoons
            MenuSectionForum.Section.CARTOON_SERIES -> R.string.tab_cartoon_series
            MenuSectionForum.Section.DOCUMENTARIES -> R.string.tab_documentaries
        },
    )

    companion object {
        private const val ARG_SECTION = "menu_section"

        fun newInstance(section: MenuSectionForum.Section): MenuSectionFragment =
            MenuSectionFragment().apply {
                arguments = Bundle().apply { putString(ARG_SECTION, section.key) }
            }
    }
}
