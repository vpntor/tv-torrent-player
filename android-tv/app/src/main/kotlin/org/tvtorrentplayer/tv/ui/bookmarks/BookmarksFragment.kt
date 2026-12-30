package org.tvtorrentplayer.tv.ui.bookmarks

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.leanback.app.RowsSupportFragment
import androidx.leanback.widget.ArrayObjectAdapter
import androidx.leanback.widget.ClassPresenterSelector
import androidx.leanback.widget.HeaderItem
import androidx.leanback.widget.ListRow
import androidx.leanback.widget.ListRowPresenter
import androidx.leanback.widget.Presenter
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.data.bookmarks.Bookmark
import org.tvtorrentplayer.tv.data.bookmarks.BookmarkIds
import org.tvtorrentplayer.tv.search.SearchTile
import org.tvtorrentplayer.tv.ui.details.TitlePage
import org.tvtorrentplayer.tv.ui.details.openTitlePage
import org.tvtorrentplayer.tv.ui.search.SearchCardPresenter

class BookmarksFragment : RowsSupportFragment() {

    private val rows = ArrayObjectAdapter(ListRowPresenter().apply { shadowEnabled = false })
    private lateinit var selector: ClassPresenterSelector
    private var renderedIds: List<String> = emptyList()
    private var renderedMinSeeders: Int? = null
    private var headingView: TextView? = null

    private var title: String = ""
        set(value) {
            field = value
            headingView?.text = value
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val rowsView = checkNotNull(super.onCreateView(inflater, container, savedInstanceState))
        val heading = TextView(inflater.context).apply {
            setPadding(48, 24, 48, 8)
            textSize = 28f
            setTextColor(inflater.context.getColor(R.color.tv_text_primary))
            isFocusable = false
            isFocusableInTouchMode = false
            text = title
        }
        headingView = heading
        return LinearLayout(inflater.context).apply {
            orientation = LinearLayout.VERTICAL
            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            addView(
                heading,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
            addView(
                rowsView,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    0,
                    1f,
                ),
            )
        }
    }

    override fun onDestroyView() {
        headingView = null
        super.onDestroyView()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val app = TvApplication.from(requireContext())
        selector = ClassPresenterSelector().apply {
            addClassPresenter(SearchTile::class.java, SearchCardPresenter())
            addClassPresenter(BookmarkRemove::class.java, removePresenter())
        }
        adapter = rows
        view.setBackgroundColor(requireContext().getColor(R.color.tv_bg))
        setOnItemViewClickedListener { _, item, _, _ ->
            when (item) {
                is SearchTile -> openFilm(item)
                is BookmarkRemove -> app.bookmarkRepository.remove(item.id)
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    app.bookmarkRepository.items,
                    app.settingsRepository.settings,
                ) { bookmarks, settings -> bookmarks to settings.minSeeders }
                    .collect { (bookmarks, minSeeders) -> show(bookmarks, minSeeders) }
            }
        }
    }

    private fun show(bookmarks: List<Bookmark>, minSeeders: Int) {
        title = BookmarkSecondTitle.line(
            BookmarkScreenTitle.line(
                BookmarkFloor.line(
                    BookmarkHeading.line(getString(R.string.tab_bookmarks), bookmarks.size),
                    minSeeders,
                ),
                bookmarks.firstOrNull()?.displayTitle.orEmpty(),
            ),
            bookmarks.getOrNull(1)?.displayTitle.orEmpty(),
        )
        val app = TvApplication.from(requireContext())
        val ids = bookmarks.map { it.id }
        if (ids == renderedIds && minSeeders == renderedMinSeeders && rows.size() > 0) return
        val keep = selectedPosition.coerceAtLeast(0)
        renderedIds = ids
        renderedMinSeeders = minSeeders
        rows.clear()
        if (bookmarks.isEmpty()) {
            val note = ArrayObjectAdapter(notePresenter())
            note.add(getString(R.string.bookmarks_empty))
            rows.add(ListRow(note))
            return
        }
        for (bookmark in bookmarks) {
            val members = app.bookmarkRepository.membersOf(bookmark)
            if (members.isEmpty()) continue
            val first = members.first()
            val tile = SearchTile(
                id = bookmark.id,
                displayTitle = bookmark.displayTitle,
                year = bookmark.year,
                posterUrl = bookmark.posterUrl,
                seeders = first.seeders,
                leechers = first.leechers,
                risky = BookmarkIds.isRisky(first.seeders, minSeeders),
                audioLanguagesUnknown = false,
                unsupportedCodec = false,
                members = members,
                seederFloor = minSeeders,
            )
            val line = ArrayObjectAdapter(selector)
            line.add(tile)
            line.add(BookmarkRemove(bookmark.id, bookmark.displayTitle))
            rows.add(
                ListRow(
                    HeaderItem(
                        BookmarkRowFilm.line(
                            BookmarkRowPeers.line(
                                BookmarkRowHeading.line(
                                    first.seeders,
                                    getString(R.string.search_card_seeders, first.seeders),
                                ),
                                if (first.leechers >= 0) {
                                    getString(
                                        R.string.search_seeders_leechers,
                                        first.seeders,
                                        first.leechers,
                                    )
                                } else {
                                    ""
                                },
                            ),
                            bookmark.displayTitle,
                        ),
                    ),
                    line,
                ),
            )
        }
        if (rows.size() == 0) {
            val note = ArrayObjectAdapter(notePresenter())
            note.add(getString(R.string.bookmarks_empty))
            rows.add(ListRow(note))
            return
        }
        view?.post {
            if (!isAdded || rows.size() == 0) return@post
            setSelectedPosition(keep.coerceAtMost(rows.size() - 1))
        }
    }

    private fun openFilm(tile: SearchTile) {
        val bookmark = TvApplication.from(requireContext()).bookmarkRepository.items.value
            .firstOrNull { it.id == tile.id }
        openTitlePage(TitlePage.from(tile, bookmark?.selectedIndex ?: 0))
    }

    private fun removePresenter() = object : Presenter() {
        override fun onCreateViewHolder(parent: ViewGroup): ViewHolder {
            val label = TextView(parent.context).apply {
                text = parent.context.getString(R.string.bookmark_remove)
                gravity = Gravity.CENTER
                minWidth = (parent.resources.displayMetrics.density * 180).toInt()
                minHeight = (parent.resources.displayMetrics.density * 64).toInt()
                textSize = 18f
                setTextColor(parent.context.getColor(R.color.tv_text_primary))
                setBackgroundResource(R.drawable.bg_button_secondary)
                isFocusable = true
                isFocusableInTouchMode = true
            }
            return ViewHolder(label)
        }

        override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
            val remove = item as BookmarkRemove
            val label = viewHolder.view as TextView
            label.text = BookmarkRemoveLabel.line(
                label.context.getString(R.string.bookmark_remove),
                remove.displayTitle,
            )
        }

        override fun onUnbindViewHolder(viewHolder: ViewHolder) = Unit
    }

    private fun notePresenter() = object : Presenter() {
        override fun onCreateViewHolder(parent: ViewGroup): ViewHolder {
            val label = TextView(parent.context).apply {
                setPadding(48, 36, 48, 36)
                textSize = 18f
                setTextColor(parent.context.getColor(R.color.tv_text_secondary))
            }
            return ViewHolder(label)
        }

        override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
            (viewHolder.view as TextView).text = item as String
        }

        override fun onUnbindViewHolder(viewHolder: ViewHolder) = Unit
    }

    companion object {
        @Volatile
        private var openOnStart = false

        fun requestOpenOnStart() {
            openOnStart = true
        }

        fun consumeOpenOnStart(): Boolean = openOnStart.also { openOnStart = false }
    }
}

data class BookmarkRemove(val id: String, val displayTitle: String)
