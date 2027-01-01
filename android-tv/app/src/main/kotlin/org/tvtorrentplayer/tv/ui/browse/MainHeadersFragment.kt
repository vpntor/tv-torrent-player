package org.tvtorrentplayer.tv.ui.browse

import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import androidx.leanback.app.HeadersSupportFragment
import androidx.leanback.widget.ArrayObjectAdapter
import androidx.leanback.widget.HeaderItem
import androidx.leanback.widget.Presenter
import androidx.leanback.widget.Row
import androidx.leanback.widget.RowHeaderPresenter
import org.tvtorrentplayer.tv.MainActivity
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.ui.bookmarks.BookmarksFragment
import org.tvtorrentplayer.tv.ui.downloads.DownloadsFragment
import org.tvtorrentplayer.tv.ui.home.HomeRowsFragment
import org.tvtorrentplayer.tv.rutracker.MenuSectionForum
import org.tvtorrentplayer.tv.ui.newfilms.NewFilmsFragment
import org.tvtorrentplayer.tv.ui.search.TvSearchFragment
import org.tvtorrentplayer.tv.ui.section.MenuSectionFragment
import org.tvtorrentplayer.tv.ui.settings.SettingsRowsFragment
import java.time.LocalDate

class MainHeadersFragment : HeadersSupportFragment() {

    private var selectedId: Long = TAB_HOME

    private var suppressHeaderCallback = false
    private var filmYears: FilmsYearMenu.Years = FilmsYearMenu.years(LocalDate.now())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedId = savedInstanceState?.getLong(STATE_SELECTED, TAB_HOME) ?: TAB_HOME

        val bookmarks = TvApplication.from(requireContext()).bookmarkRepository.items.value
        filmYears = FilmsYearMenu.years(LocalDate.now())
        val filmsWord = getString(R.string.tab_new_films)

        adapter = ArrayObjectAdapter(HeaderItemPresenter()).apply {
            add(Row(HeaderItem(TAB_HOME, getString(R.string.tab_home))))
            add(Row(HeaderItem(TAB_SEARCH, getString(R.string.tab_search))))
            add(
                Row(
                    HeaderItem(
                        TAB_BOOKMARKS,
                        BookmarkTabLabel.line(getString(R.string.tab_bookmarks), bookmarks.size),
                    ),
                ),
            )
            add(Row(HeaderItem(TAB_NEW_FILMS, FilmsYearMenu.label(filmsWord, filmYears.current))))
            add(Row(HeaderItem(TAB_PREVIOUS_FILMS, FilmsYearMenu.label(filmsWord, filmYears.previous))))
            add(Row(HeaderItem(TAB_TV_SERIES, getString(R.string.tab_tv_series))))
            add(Row(HeaderItem(TAB_CARTOONS, getString(R.string.tab_cartoons))))
            add(Row(HeaderItem(TAB_CARTOON_SERIES, getString(R.string.tab_cartoon_series))))
            add(Row(HeaderItem(TAB_DOCUMENTARIES, getString(R.string.tab_documentaries))))
            add(Row(HeaderItem(TAB_DOWNLOADS, getString(R.string.tab_downloads))))
            add(Row(HeaderItem(TAB_SETTINGS, getString(R.string.tab_settings))))
        }

        setOnHeaderViewSelectedListener { _, header ->
            if (suppressHeaderCallback || header == null) return@setOnHeaderViewSelectedListener
            if (header.id != selectedId) {
                selectedId = header.id
                showTab(selectedId)
            }
        }

        setOnHeaderClickedListener { _, _ ->
            (activity as? MainActivity)?.enterMainFromSidebar()
        }

        if (savedInstanceState == null) {
            val initial = when {
                TvSearchFragment.peekPendingQuery() != null -> TAB_SEARCH
                NewFilmsFragment.consumeOpenOnStart() -> TAB_NEW_FILMS
                BookmarksFragment.consumeOpenOnStart() -> TAB_BOOKMARKS
                else -> TAB_HOME
            }

            suppressHeaderCallback = true
            selectedId = initial
            val openInitial = Runnable {

                if (!isAdded) return@Runnable
                if (selectedId == initial) showTab(initial)
            }
            view?.post(openInitial) ?: requireActivity().window.decorView.post(openInitial)
        }
    }

    fun showTab(tabId: Long) {
        suppressHeaderCallback = true
        val index = tabIndex(tabId)

        runCatching { setSelectedPosition(index, false) }
        view?.post { suppressHeaderCallback = false }

        val fm = requireActivity().supportFragmentManager
        val current = fm.findFragmentById(R.id.content_frame)
        val alreadyShowing = selectedId == tabId && when (tabId) {
            TAB_HOME -> current is HomeRowsFragment
            TAB_SEARCH -> current is TvSearchFragment
            TAB_NEW_FILMS -> current is NewFilmsFragment && current.listingYear() == filmYears.current
            TAB_PREVIOUS_FILMS -> current is NewFilmsFragment && current.listingYear() == filmYears.previous
            TAB_TV_SERIES -> current is MenuSectionFragment &&
                current.section() == MenuSectionForum.Section.TV_SERIES
            TAB_CARTOONS -> current is MenuSectionFragment &&
                current.section() == MenuSectionForum.Section.CARTOONS
            TAB_CARTOON_SERIES -> current is MenuSectionFragment &&
                current.section() == MenuSectionForum.Section.CARTOON_SERIES
            TAB_DOCUMENTARIES -> current is MenuSectionFragment &&
                current.section() == MenuSectionForum.Section.DOCUMENTARIES
            TAB_BOOKMARKS -> current is BookmarksFragment
            TAB_DOWNLOADS -> current is DownloadsFragment
            TAB_SETTINGS -> current is SettingsRowsFragment
            else -> false
        }
        selectedId = tabId
        if (alreadyShowing) {
            if (current is TvSearchFragment) current.tryRunPendingQuery()
            return
        }

        (activity as? MainActivity)?.popOverlay(notifyDismiss = false)
        val fragment = when (tabId) {
            TAB_HOME -> HomeRowsFragment()
            TAB_SEARCH -> TvSearchFragment()
            TAB_NEW_FILMS -> NewFilmsFragment.newInstance(filmYears.current)
            TAB_PREVIOUS_FILMS -> NewFilmsFragment.newInstance(filmYears.previous)
            TAB_TV_SERIES -> MenuSectionFragment.newInstance(MenuSectionForum.Section.TV_SERIES)
            TAB_CARTOONS -> MenuSectionFragment.newInstance(MenuSectionForum.Section.CARTOONS)
            TAB_CARTOON_SERIES -> MenuSectionFragment.newInstance(MenuSectionForum.Section.CARTOON_SERIES)
            TAB_DOCUMENTARIES -> MenuSectionFragment.newInstance(MenuSectionForum.Section.DOCUMENTARIES)
            TAB_BOOKMARKS -> BookmarksFragment()
            TAB_DOWNLOADS -> DownloadsFragment()
            TAB_SETTINGS -> SettingsRowsFragment()
            else -> HomeRowsFragment()
        }
        if (fm.backStackEntryCount > 0) {
            fm.popBackStack(null, androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE)
        }
        val transaction = fm.beginTransaction().replace(R.id.content_frame, fragment)
        if (fm.isStateSaved) transaction.commitAllowingStateLoss() else transaction.commit()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        verticalGridView?.setOnKeyInterceptListener { event ->
            if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyInterceptListener false
            val host = activity as? MainActivity
            if (host?.pullFocusIntoOpenTitle(event.keyCode) == true) {
                return@setOnKeyInterceptListener true
            }
            when (SidebarFocus.keyForKeyCode(event.keyCode)) {
                SidebarFocus.Key.Up -> step(-1)
                SidebarFocus.Key.Down -> step(1)
                SidebarFocus.Key.Right, SidebarFocus.Key.Select -> {
                    host?.enterMainFromSidebar()
                    true
                }
                SidebarFocus.Key.Left, null -> false
            }
        }
    }

    fun focusHeaders(): Boolean = focusSelectedHeader()

    private fun tabIndex(tabId: Long): Int {
        val rows = adapter ?: return 0
        for (i in 0 until rows.size()) {
            if ((rows.get(i) as? Row)?.headerItem?.id == tabId) return i
        }
        return 0
    }

    fun selectedHeaderView(): View? {
        val grid = verticalGridView ?: return null
        return grid.findViewHolderForAdapterPosition(selectedPosition)?.itemView ?: grid
    }

    fun focusSelectedHeader(): Boolean {
        val header = selectedHeaderView()
        if (header != null) return header.requestFocus()
        view?.requestFocus()
        return view != null
    }

    fun step(delta: Int): Boolean {
        val count = adapter?.size() ?: return false
        if (count <= 0) return false
        val next = (selectedPosition + delta).coerceIn(0, count - 1)
        val tabId = (adapter?.get(next) as? Row)?.headerItem?.id
        if (tabId != null && tabId != selectedId) {
            showTab(tabId)
        } else if (next != selectedPosition) {
            runCatching { setSelectedPosition(next, false) }
        }
        val item = verticalGridView?.findViewHolderForAdapterPosition(next)?.itemView
        if (item != null) {
            item.requestFocus()
        } else {
            view?.post { focusSelectedHeader() }
        }
        return true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(STATE_SELECTED, selectedId)
    }

    companion object {
        const val TAB_HOME = 0L
        const val TAB_SEARCH = 1L
        const val TAB_NEW_FILMS = 2L
        const val TAB_BOOKMARKS = 3L
        const val TAB_SETTINGS = 4L
        const val TAB_PREVIOUS_FILMS = 5L
        const val TAB_TV_SERIES = 6L
        const val TAB_CARTOONS = 7L
        const val TAB_CARTOON_SERIES = 8L
        const val TAB_DOCUMENTARIES = 9L
        const val TAB_DOWNLOADS = 10L
        private const val STATE_SELECTED = "selected_tab"
    }
}

private class HeaderItemPresenter : RowHeaderPresenter() {
    override fun onBindViewHolder(viewHolder: Presenter.ViewHolder, item: Any) {
        super.onBindViewHolder(viewHolder, item)
        val view = viewHolder.view
        view.isFocusable = true
        val tv = view as? android.widget.TextView ?: return
        tv.textSize = 20f
        fun paint() {
            val active = view.isSelected || view.hasFocus()
            tv.setTextColor(
                view.context.getColor(if (active) R.color.tv_accent else R.color.tv_text_secondary),
            )
        }
        paint()
        view.setOnFocusChangeListener { _, _ -> paint() }
    }
}
