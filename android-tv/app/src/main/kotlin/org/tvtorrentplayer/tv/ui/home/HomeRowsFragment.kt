package org.tvtorrentplayer.tv.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.leanback.app.RowsSupportFragment
import androidx.leanback.widget.ArrayObjectAdapter
import androidx.leanback.widget.HeaderItem
import androidx.leanback.widget.ListRow
import androidx.leanback.widget.ListRowPresenter
import androidx.leanback.widget.Presenter
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.MainActivity
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.data.continuewatching.ContinueWatchingCard
import org.tvtorrentplayer.tv.search.SearchTile
import org.tvtorrentplayer.tv.ui.ChipWrapLayout
import org.tvtorrentplayer.tv.ui.ShelfDiff
import org.tvtorrentplayer.tv.ui.details.ReleaseDetailsModel
import org.tvtorrentplayer.tv.ui.details.TitlePage
import org.tvtorrentplayer.tv.ui.details.openTitlePage
import org.tvtorrentplayer.tv.ui.search.ClearChipLabel
import org.tvtorrentplayer.tv.ui.search.SearchCardPresenter

class HomeRowsFragment : RowsSupportFragment() {

    private val rowsAdapter = ArrayObjectAdapter(ListRowPresenter())
    private val popularTiles = MutableStateFlow<List<SearchTile>>(emptyList())

    private var rendered = emptyMap<HomeShelfOrder.Row, ListRow>()
    private var lastCards = emptyList<ContinueWatchingCard>()
    private var lastQueries = emptyList<String>()
    private var lastPopular = emptyList<SearchTile>()

    private object OpenSearchAction

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        adapter = rowsAdapter
        view.setBackgroundColor(requireContext().getColor(R.color.tv_bg))

        setOnItemViewClickedListener { _, item, _, _ ->
            when (item) {
                is ContinueWatchingCard -> openTitlePage(TitlePage.from(item.entry))
                is SearchTile -> openTitlePage(TitlePage.from(item))
                is String -> {
                    (activity as? MainActivity)?.openSearchWithQuery(item)
                }
                OpenSearchAction -> {
                    (activity as? MainActivity)?.openSearchWithQuery("")
                    (activity as? MainActivity)?.openSearchTab()
                }
            }
        }

        val app = TvApplication.from(requireContext())
        viewLifecycleOwner.lifecycleScope.launch {
            app.searchRepository.popularFilms { tiles ->
                if (isAdded) popularTiles.value = tiles
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    app.continueWatchingRepository.cards,
                    app.recentSearchesRepository.recentQueries,
                    popularTiles,
                ) { cw, recent, popular ->
                    Triple(cw, recent, popular)
                }.collect { (cw, recent, popular) ->
                    rebuildHomeRows(cw, recent, popular)
                }
            }
        }
    }

    private fun rebuildHomeRows(
        cw: List<ContinueWatchingCard>,
        queries: List<String>,
        popular: List<SearchTile>,
    ) {
        val plan = HomeShelfOrder.rows(
            continueWatchingCount = cw.size,
            hasPopular = popular.isNotEmpty(),

            hasRecent = true,
            hasStartHere = cw.isEmpty(),
        )

        val cardsChanged = cw != lastCards
        val next = plan.associateWith { row ->
            val changed = when (row) {
                HomeShelfOrder.Row.StartHere -> false
                is HomeShelfOrder.Row.ContinueWatching -> cardsChanged
                HomeShelfOrder.Row.Popular -> popular != lastPopular
                HomeShelfOrder.Row.RecentSearches -> queries != lastQueries
            }
            rendered[row]?.takeUnless { changed } ?: renderRow(row, cw, queries, popular)
        }
        rowsAdapter.setItems(next.values.toList(), ShelfDiff)
        rendered = next
        lastCards = cw
        lastQueries = queries
        lastPopular = popular
    }

    private fun renderRow(
        row: HomeShelfOrder.Row,
        cw: List<ContinueWatchingCard>,
        queries: List<String>,
        popular: List<SearchTile>,
    ): ListRow {
        return when (row) {
            HomeShelfOrder.Row.StartHere -> buildHeroShelf()
            is HomeShelfOrder.Row.ContinueWatching -> continueWatchingRow(
                cw.subList(row.fromIndex, row.fromIndex + row.count),
                titled = row.fromIndex == 0,
                shelfSize = cw.size,
            )
            HomeShelfOrder.Row.Popular -> buildPopularShelf(popular)
            HomeShelfOrder.Row.RecentSearches ->
                if (queries.isEmpty()) {
                    buildEmptyShelf(
                        R.string.shelf_recent_searches,
                        R.string.shelf_empty_recent,
                        R.string.shelf_empty_recent_hint,
                    )
                } else {
                    buildQueryShelf(queries)
                }
        }
    }

    private fun buildHeroShelf(): ListRow {
        val presenter = object : Presenter() {
            override fun onCreateViewHolder(parent: ViewGroup): ViewHolder {
                val view = LayoutInflater.from(parent.context).inflate(R.layout.item_home_hero, parent, false)
                return ViewHolder(view)
            }

            override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) = Unit

            override fun onUnbindViewHolder(viewHolder: ViewHolder) = Unit
        }
        val list = ArrayObjectAdapter(presenter)
        list.add(OpenSearchAction)
        return ListRow(
            HeaderItem(
                StartHereHeading.line(
                    getString(R.string.shelf_start_here),
                    getString(R.string.home_hero_cta),
                ),
            ),
            list,
        )
    }

    private fun continueWatchingRow(
        cards: List<ContinueWatchingCard>,
        titled: Boolean,
        shelfSize: Int,
    ): ListRow {
        val list = ArrayObjectAdapter(ContinueWatchingCardPresenter())
        cards.forEach { list.add(it) }
        val title = if (titled) {
            CwFourthFilm.line(
                CwThirdFilm.line(
                    CwSecondFilm.line(
                        CwHeadingFilm.line(
                            CwHeadingPercent.line(
                                ContinueWatchingHeading.line(getString(R.string.shelf_continue_watching), shelfSize),
                                cards.firstOrNull()?.progressPercent,
                            ),
                            ReleaseDetailsModel.couchTitle(cards.firstOrNull()?.entry?.display_title.orEmpty()),
                        ),
                        ReleaseDetailsModel.couchTitle(cards.getOrNull(1)?.entry?.display_title.orEmpty()),
                    ),
                    ReleaseDetailsModel.couchTitle(cards.getOrNull(2)?.entry?.display_title.orEmpty()),
                ),
                ReleaseDetailsModel.couchTitle(cards.getOrNull(3)?.entry?.display_title.orEmpty()),
            )
        } else {
            ""
        }
        return ListRow(HeaderItem(title), list)
    }

    private fun buildPopularShelf(tiles: List<SearchTile>): ListRow {
        val list = ArrayObjectAdapter(SearchCardPresenter())
        tiles.forEach { list.add(it) }
        val heading = PopularHeading.line(getString(R.string.shelf_popular), tiles.size)
        val seriesCount = tiles.count { tile ->
            val titleRaw = tile.members.firstOrNull()?.titleRaw ?: return@count false
            ReleaseDetailsModel.seriesChip(titleRaw) != null
        }
        return ListRow(
            HeaderItem(
                PopularEighthTitle.line(
                    PopularSeventhTitle.line(
                        PopularSixthTitle.line(
                            PopularFifthTitle.line(
                                PopularFourthTitle.line(
                                    PopularThirdTitle.line(
                                        PopularSecondTitle.line(
                                            PopularFirstTitle.line(
                                                PopularSeries.line(heading, seriesCount),
                                                tiles.firstOrNull()?.displayTitle.orEmpty(),
                                            ),
                                            tiles.getOrNull(1)?.displayTitle.orEmpty(),
                                        ),
                                        tiles.getOrNull(2)?.displayTitle.orEmpty(),
                                    ),
                                    tiles.getOrNull(3)?.displayTitle.orEmpty(),
                                ),
                                tiles.getOrNull(4)?.displayTitle.orEmpty(),
                            ),
                            tiles.getOrNull(5)?.displayTitle.orEmpty(),
                        ),
                        tiles.getOrNull(6)?.displayTitle.orEmpty(),
                    ),
                    tiles.getOrNull(7)?.displayTitle.orEmpty(),
                ),
            ),
            list,
        )
    }

    private fun buildQueryShelf(queries: List<String>): ListRow {
        val repository = TvApplication.from(requireContext()).recentSearchesRepository
        val presenter = object : Presenter() {
            override fun onCreateViewHolder(parent: ViewGroup): ViewHolder {
                return ViewHolder(ChipWrapLayout(parent.context))
            }

            override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
                val wrap = viewHolder.view as ChipWrapLayout
                wrap.removeAllViews()
                val queries = item as? List<*> ?: return
                for (query in queries) {
                    val text = query as? String ?: continue
                    val chip = LayoutInflater.from(wrap.context)
                        .inflate(R.layout.item_chip, wrap, false) as TextView
                    chip.text = text
                    chip.setOnClickListener {
                        (activity as? MainActivity)?.openSearchWithQuery(text)
                    }
                    wrap.addView(chip)
                }
                if (queries.isNotEmpty()) {
                    val clear = LayoutInflater.from(wrap.context)
                        .inflate(R.layout.item_chip, wrap, false) as TextView
                    clear.text = ClearChipLabel.line(
                        wrap.context.getString(R.string.recent_clear),
                        queries.size,
                    )
                    clear.setOnClickListener {
                        viewLifecycleOwner.lifecycleScope.launch {
                            repository.clear()
                        }
                    }
                    wrap.addView(clear)
                }
            }

            override fun onUnbindViewHolder(viewHolder: ViewHolder) {
                (viewHolder.view as ChipWrapLayout).removeAllViews()
            }
        }
        val listAdapter = ArrayObjectAdapter(presenter)
        listAdapter.add(queries)
        return ListRow(
            HeaderItem(
                RecentSecondQuery.line(
                    RecentFirstQuery.line(
                        RecentHeading.line(getString(R.string.shelf_recent_searches), queries.size),
                        queries.firstOrNull().orEmpty(),
                    ),
                    queries.getOrNull(1).orEmpty(),
                ),
            ),
            listAdapter,
        )
    }

    private fun buildEmptyShelf(headerRes: Int, titleRes: Int, bodyRes: Int): ListRow {
        val presenter = object : Presenter() {
            override fun onCreateViewHolder(parent: ViewGroup): ViewHolder {
                val view = LayoutInflater.from(parent.context).inflate(R.layout.item_empty_shelf, parent, false)
                return ViewHolder(view)
            }

            override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
                viewHolder.view.findViewById<TextView>(R.id.empty_title).setText(titleRes)
                viewHolder.view.findViewById<TextView>(R.id.empty_body).setText(bodyRes)
            }

            override fun onUnbindViewHolder(viewHolder: ViewHolder) = Unit
        }
        val listAdapter = ArrayObjectAdapter(presenter)
        listAdapter.add(titleRes)
        return ListRow(HeaderItem(getString(headerRes)), listAdapter)
    }
}
