package org.tvtorrentplayer.tv.ui.newfilms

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
import org.tvtorrentplayer.tv.search.NewFilmsResult
import org.tvtorrentplayer.tv.search.SearchTile
import org.tvtorrentplayer.tv.ui.browse.FilmsYearMenu
import org.tvtorrentplayer.tv.ui.details.TitlePage
import org.tvtorrentplayer.tv.ui.details.openTitlePage
import org.tvtorrentplayer.tv.ui.search.SearchCardPresenter
import org.tvtorrentplayer.tv.ui.search.SearchTileDiff

class NewFilmsFragment : VerticalGridSupportFragment() {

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
        title = FilmsYearMenu.label(getString(R.string.tab_new_films), listingYear())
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
        val year = listingYear()
        val peeked = app.searchRepository.peekYearFilms(year)
        applyPaint(
            NewFilmsPaint.decide(
                hasCards = peeked != null,
                fetchedAtMs = peeked?.fetchedAtMs ?: 0L,
                nowMs = System.currentTimeMillis(),
            ),
            peeked,
        )
        viewLifecycleOwner.lifecycleScope.launch {
            val page = app.searchRepository.currentYearFilmsPage(year)
            if (!isAdded) return@launch
            val cached = page.cached
            val decision = NewFilmsPaint.decide(
                hasCards = cached != null,
                fetchedAtMs = cached?.fetchedAtMs ?: 0L,
                nowMs = System.currentTimeMillis(),
            )
            applyPaint(decision, cached)
            if (!decision.refreshInBackground) return@launch
            val fresh = app.searchRepository.refreshCurrentYearFilms(year)
            if (!isAdded) return@launch
            when (fresh) {
                is NewFilmsResult.Ready -> showReady(fresh)
                is NewFilmsResult.SectionMissing -> {
                    if (cards.size() == 0) showStatus(getString(R.string.new_films_missing, fresh.year))
                }
                is NewFilmsResult.Failed -> {
                    if (cards.size() == 0) showStatus(getString(R.string.new_films_failed))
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
                statusView?.text = getString(R.string.new_films_loading)
            }
        }
    }

    private fun showReady(result: NewFilmsResult.Ready) {
        progressBarManager.hide()
        title = getString(R.string.new_films_header, result.year)
        if (result.tiles.isEmpty()) {
            cards.clear()
            showStatus(getString(R.string.new_films_empty, result.year))
            return
        }
        title = NewFilmsHeading.line(
            getString(R.string.new_films_header, result.year),
            result.tiles.size,
        )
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

    fun listingYear(): Int {
        val year = arguments?.getInt(ARG_YEAR, 0) ?: 0
        return if (year in 1900..2100) year else java.time.Year.now().value
    }

    companion object {
        private const val ARG_YEAR = "films_year"

        @Volatile
        private var openOnStart = false

        fun newInstance(year: Int): NewFilmsFragment = NewFilmsFragment().apply {
            arguments = Bundle().apply { putInt(ARG_YEAR, year) }
        }

        fun requestOpenOnStart() {
            openOnStart = true
        }

        fun consumeOpenOnStart(): Boolean = openOnStart.also { openOnStart = false }
    }
}
