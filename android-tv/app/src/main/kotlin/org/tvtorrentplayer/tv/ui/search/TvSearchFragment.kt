package org.tvtorrentplayer.tv.ui.search

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.result.contract.ActivityResultContracts
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.leanback.app.SearchSupportFragment
import androidx.leanback.widget.ArrayObjectAdapter
import androidx.leanback.widget.HeaderItem
import androidx.leanback.widget.ListRow
import androidx.leanback.widget.ListRowPresenter
import androidx.leanback.widget.Presenter
import androidx.leanback.widget.SearchBar
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.MainActivity
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.data.AudioLanguageCatalog
import org.tvtorrentplayer.tv.model.NodeStatus
import org.tvtorrentplayer.tv.search.SearchTile
import org.tvtorrentplayer.tv.search.SearchUiState
import org.tvtorrentplayer.tv.auth.TvAuthPrompt
import org.tvtorrentplayer.tv.cloudflare.CloudflareClearanceActivity
import org.tvtorrentplayer.tv.ui.ChipWrapLayout
import org.tvtorrentplayer.tv.ui.ShelfDiff
import org.tvtorrentplayer.tv.ui.details.TitlePage
import org.tvtorrentplayer.tv.ui.details.openTitlePage
import org.tvtorrentplayer.tv.ui.error.ErrorStateFragment
import org.tvtorrentplayer.tv.ui.home.RecentHeading

class TvSearchFragment : SearchSupportFragment(), SearchSupportFragment.SearchResultProvider {

    private val voiceRequest = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)

    private val voiceLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK || isHidden || view == null) return@registerForActivityResult
        val title = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()?.trim().orEmpty()
        if (title.isNotEmpty() && gateOpen) {
            lastSubmittedQuery = title
            applySearchQuery(title, true)
        }
    }

    private val clearanceLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                viewLifecycleOwner.lifecycleScope.launch {
                    app.searchRepository.onClearanceCompleted()
                    app.playbackGate.onAuthFinished()
                }
            } else {
                app.playbackGate.onAuthCancelled()
            }
        }

    private val searchErrorKey = "search_error_action"
    private var viaNode = false
    private var dismissedGate = false
    private var retryingNode = false

    fun cancelNodeRetry(): Boolean {
        if (!retryingNode) return false
        retryingNode = false
        dismissedGate = true
        clearPendingQuery()
        resultsAdapter.clear()
        (activity as? MainActivity)?.focusSidebar()
        return true
    }

    private var gateOpen = false
    private var errorTag: String? = null
    private val resultsAdapter = ArrayObjectAdapter(ListRowPresenter())

    private lateinit var viewModel: SearchViewModel
    private lateinit var app: TvApplication

    private var lastSubmittedQuery: String? = null
    private var resultsQueryInField: String? = null
    private var applyingQuery = false
    private var phone: PhoneSearch? = null
    private var keyboard: SearchKeyboardView? = null
    private var lastCard: SearchResultPosition? = null

    private val focusWatch = ViewTreeObserver.OnGlobalFocusChangeListener { _, newFocus ->
        syncSearchKeyboard()
        val editor = findSearchBar(view)?.let { findSearchEditor(it) }
        if (editor != null && newFocus === editor) hideSystemIme(editor)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = TvApplication.from(requireContext())
        viewModel = ViewModelProvider(this, SearchViewModelFactory(app))[SearchViewModel::class.java]
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        phone = PhoneSearch(
            requireContext(), viewLifecycleOwner.lifecycleScope,
            enqueue = { link -> if (acceptPhoneInput()) app.phoneDownloads.enqueue(link) else null },
            submit = ::submitFromPhone,
        )
        view.findViewById<View>(R.id.search_qr_shortcut).setOnClickListener { phone?.show() }
        view.findViewById<View>(R.id.search_voice).apply {
            visibility = if (voiceRequest.resolveActivity(context.packageManager) != null) View.VISIBLE else View.GONE
            setOnClickListener { launchVoiceSearch() }
        }
        ensureKeyboard(view)
        view.viewTreeObserver.addOnGlobalFocusChangeListener(focusWatch)
        disarmSearchUntilEntered()

        title = getString(R.string.app_name)
        badgeDrawable = null
        view?.setBackgroundColor(requireContext().getColor(R.color.tv_bg))
        setSearchResultProvider(this)

        setOnItemViewSelectedListener { holder, item, _, row ->
            if (item is SearchTile && row is ListRow && holder?.view?.hasFocus() == true) {
                rememberCard(item, row)
            }
        }
        setOnItemViewClickedListener { _, item, _, row ->
            when (item) {
                is SearchTile -> {
                    if (row is ListRow) rememberCard(item, row)
                    openTitlePage(TitlePage.from(item))
                }
                is SearchLanguageItem -> viewModel.toggleLanguage(item.code)
                is String -> {
                    val rowId = (row as? ListRow)?.headerItem?.id ?: -1L
                    val query = SearchRowActivation.suggestionQuery(item, rowId, ROW_SUGGEST)
                        ?: return@setOnItemViewClickedListener
                    if (!gateOpen) {
                        requestGate()
                        return@setOnItemViewClickedListener
                    }
                    lastSubmittedQuery = query
                    applySearchQuery(query, true)
                }
            }
        }

        parentFragmentManager.setFragmentResultListener(
            searchErrorKey,
            viewLifecycleOwner,
        ) { _, bundle ->
            val wasGate = errorTag in setOf("err_node", "err_rt", "err_auth")
            errorTag = null
            if (bundle.getBoolean(ErrorStateFragment.RESULT_DISMISSED)) {
                dismissedGate = wasGate
                if (wasGate) clearPendingQuery()
                view?.post { if (gateOpen) focusSearchBar() else (activity as? MainActivity)?.focusSidebar() }
            } else if (bundle.getBoolean(ErrorStateFragment.RESULT_ACTION)) {
                dismissedGate = false
                if (bundle.getBoolean(ErrorStateFragment.RESULT_PRIMARY_RETRIES, true)) {
                    val retry = lastSubmittedQuery?.takeUnless { wasGate }
                    if (viaNode) {
                        resultsAdapter.clear()
                        addStatusRow(getString(R.string.node_retry_progress))
                        retryingNode = true
                        val job = app.nodeRepository.refreshHealth()
                        viewLifecycleOwner.lifecycleScope.launch {
                            job.join()
                            if (!retryingNode) return@launch
                            retryingNode = false
                            resultsAdapter.clear()
                            if (job.isCancelled || !viaNode || dismissedGate) return@launch
                            when (app.nodeRepository.status.value) {
                                NodeStatus.Reachable, NodeStatus.Degraded -> retry?.let(viewModel::submitQuery)
                                else -> Unit
                            }
                        }
                    } else retry?.let(viewModel::submitQuery)
                } else {
                    dismissedGate = wasGate
                    view?.post { if (gateOpen) focusSearchBar() else (activity as? MainActivity)?.focusSidebar() }
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {

                combine(
                    app.nodeRepository.status,
                    app.settingsRepository.settings,
                ) { status, settings -> status to settings }
                    .collect { (status, settings) ->
                        if (viaNode != settings.searchViaHomeNode) dismissedGate = false
                        viaNode = settings.searchViaHomeNode
                        if (!viaNode) {
                            openTvDirectGate()
                        } else {
                            runNodeGate(status)
                        }
                    }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collectLatest { renderState(it) }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.recentQueries.collect { refreshSuggestionStrip() }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.authPrompts.collect { prompt ->
                    when (prompt) {
                        TvAuthPrompt.SignIn -> openSignIn()
                        TvAuthPrompt.CloudflareClearance ->
                            clearanceLauncher.launch(
                                CloudflareClearanceActivity.intent(requireContext()),
                            )
                    }
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.settingsRepository.settings.collect { settings ->
                    if (viewModel.uiState.value is SearchUiState.Results) {
                        viewModel.refilter()
                    }
                }
            }
        }

        view?.post { tryRunPendingQuery() }
    }

    override fun onResume() {
        super.onResume()
        if (!isHidden) phone?.resume()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (hidden) phone?.pause() else if (isResumed) phone?.resume()
    }

    override fun onPause() {
        phone?.pause()
        super.onPause()
    }

    override fun onDestroyView() {
        phone = null
        view?.viewTreeObserver?.removeOnGlobalFocusChangeListener(focusWatch)
        keyboard = null
        gateOpen = false
        retryingNode = false
        errorTag = null
        super.onDestroyView()
    }

    private fun openTvDirectGate() {
        val activity = activity as? MainActivity ?: return
        if (errorTag?.startsWith("err_node") == true ||
            errorTag?.startsWith("err_rt") == true ||
            errorTag == "err_auth"
        ) {
            activity.popOverlay(notifyDismiss = false)
            errorTag = null
        }
        if (gateOpen && view?.isLaidOut == true && pendingQuery() == null) return
        gateOpen = true
        applyGateUi()
        view?.post {
            tryRunPendingQuery()
            if (pendingQuery() == null && lastSubmittedQuery == null) {
                focusSearchBar()
            }
        }
    }

    internal fun tryRunPendingQuery() {
        val q = pendingQuery() ?: return
        if (!gateOpen) return
        clearPendingQuery()
        lastSubmittedQuery = q
        applySearchQuery(q, true)
    }

    override fun getResultsAdapter(): ArrayObjectAdapter = resultsAdapter

    override fun onQueryTextChange(newQuery: String): Boolean {
        viewModel.onQueryChange(newQuery)
        val recent = viewModel.recentQueries.value
        val suggestions = app.searchRepository.suggestionListFor(newQuery, recent)
        if (suggestions.isNotEmpty()) {
            appendSuggestionsRow(suggestions)
        }
        refreshSuggestionStrip()
        return true
    }

    override fun onQueryTextSubmit(query: String): Boolean {
        if (!gateOpen) {
            requestGate()
            return false
        }
        lastSubmittedQuery = query.trim()
        viewModel.submitQuery(query)
        return true
    }

    override fun startRecognition() = Unit

    private fun launchVoiceSearch() {
        if (!gateOpen) {
            requestGate()
            return
        }
        try {
            voiceLauncher.launch(voiceRequest)
        } catch (_: ActivityNotFoundException) {
            voiceUnavailable()
        } catch (_: SecurityException) {
            voiceUnavailable()
        }
    }

    private fun voiceUnavailable() {
        view?.findViewById<View>(R.id.search_qr_shortcut)?.requestFocus()
        view?.findViewById<View>(R.id.search_voice)?.visibility = View.GONE
        Toast.makeText(requireContext(), R.string.search_voice_unavailable, Toast.LENGTH_SHORT).show()
    }

    private suspend fun renderState(state: SearchUiState) {
        when (state) {
            SearchUiState.Idle -> {
                resultsAdapter.clear()
            }
            SearchUiState.Loading -> {

                landedQuery = null
                lastCard = null
                resultsAdapter.clear()
                addStatusRow(getString(R.string.search_loading))
            }
            is SearchUiState.Error -> {
                resultsAdapter.clear()

                if (!viaNode && state.code == "NODE_UNREACHABLE") return
                if (!viaNode && state.code in setOf("RUTRACKER_AUTH_REQUIRED", "RUTRACKER_CLOUDFLARE")) {
                    addStatusRow(mapError(state).first)
                    return
                }
                if (state.isNothingFound) {
                    showSearchError(
                        getString(R.string.error_nothing_found),
                        getString(R.string.action_search_again),
                        "err_nothing",
                        retries = false,
                    )
                } else {
                    val (msg, retry) = mapError(state)
                    val unavailable = state.code == "RUTRACKER_UNAVAILABLE"
                    showSearchError(
                        msg,
                        getString(R.string.action_retry),
                        "err_search_${state.code}",
                        retries = retry,
                        hint = when {
                            unavailable && viaNode -> getString(R.string.node_upstream_hint)
                            viaNode && state.code == "NODE_UNREACHABLE" -> getString(R.string.node_retry_hint)
                            else -> null
                        },
                        showSettings = unavailable || (viaNode && state.code == "NODE_UNREACHABLE"),
                    )
                }
            }
            is SearchUiState.Results -> {
                if (SearchRowActivation.shouldWriteResultsIntoField(
                        state.query,
                        resultsQueryInField,
                        applyingQuery,
                    )
                ) {
                    resultsQueryInField = state.query
                    applySearchQuery(state.query, false)
                    lastSubmittedQuery = state.query
                }
                val settings = app.settingsRepository.settings.first()
                rebuildResultRows(state, settings.audioLanguageCodes)
            }
        }
    }

    private fun mapError(state: SearchUiState.Error): Pair<String, Boolean> {
        val msg = when (state.code) {
            "RUTRACKER_UNAVAILABLE" -> getString(if (viaNode) R.string.node_upstream else R.string.error_rutracker_unreachable)
            "RUTRACKER_AUTH_REQUIRED" -> getString(if (viaNode) R.string.error_sign_in_required else R.string.error_sign_in_required_tv)
            "RUTRACKER_CLOUDFLARE" -> getString(R.string.error_cloudflare_required)
            "NODE_UNREACHABLE" -> getString(R.string.error_node_unavailable)
            "UPSTREAM_TIMEOUT" -> getString(R.string.error_upstream_timeout)
            else -> state.message.ifBlank { getString(R.string.error_rutracker_unreachable) }
        }
        return msg to state.retryable
    }

    private suspend fun rebuildResultRows(
        state: SearchUiState.Results,
        audioLangs: List<String>,
    ) {

        val rows = mutableListOf(languageRow(audioLangs))
        if (state.normalizing) {
            val line = state.normalizeStatus
            rows += statusRow(
                if (line != null) {
                    getString(R.string.search_normalizing, line)
                } else {
                    getString(R.string.search_normalizing_generic)
                },
            )
        } else if (state.normalizeStatus != null) {
            rows += statusRow(state.normalizeStatus)
        }
        if (state.suggestions.isNotEmpty()) {
            val stored = app.recentSearchesRepository.recentQueries.first()
            val stillStored = state.suggestions.filter { suggestion ->
                stored.any { it.equals(suggestion, ignoreCase = true) }
            }
            if (stillStored.isNotEmpty()) rows += suggestionsRow(stillStored)
        }
        if (state.tiles.isEmpty() && !state.normalizing) {
            rows += statusRow(getString(R.string.search_no_matches_after_filter))
        } else if (state.tiles.isNotEmpty()) {
            val language = audioLangs.map { audioLanguageLabel(it) }.filter { it.isNotBlank() }.joinToString(", ")
            rows += tilesRow(state.tiles, language)
        }
        val riskyTiles = state.tiles.filter { it.risky }
        if (riskyTiles.isNotEmpty()) {
            val note = getString(R.string.badge_risky, riskyTiles.first().seederFloor)
            val header = RiskyHeading.line(note, riskyTiles.size)
            if (header != null) {
                rows += statusRow(note, header)
            }
        }
        resultsAdapter.setItems(rows, ShelfDiff)
        if (state.tiles.isNotEmpty()) landOnFirstResult(state.query)
    }

    private var landedQuery: String? = null

    private fun rememberCard(item: SearchTile, row: ListRow) {
        val position = (row.adapter as? ArrayObjectAdapter)?.indexOf(item) ?: return
        if (position >= 0) lastCard = SearchResultPosition(item.id, position)
    }

    internal fun collapseKeyboard(): Boolean {
        val board = keyboard?.takeIf { it.isShown } ?: return false
        board.visibility = View.GONE
        if (!focusResults()) (activity as? MainActivity)?.leaveToSidebar()
        return true
    }

    private fun landOnFirstResult(query: String) {
        if (query.isBlank() || landedQuery == query) return
        landedQuery = query
        view?.post {
            if (landedQuery == query) focusResults(first = true)
        }
    }

    internal fun focusResults(first: Boolean = false): Boolean {
        if (!isAdded || isHidden || view?.isShown != true) return false
        val rowFragment = rowsSupportFragment ?: return false
        val index = (0 until resultsAdapter.size()).firstOrNull { i ->
            (resultsAdapter.get(i) as? ListRow)?.headerItem?.id == ROW_RESULTS
        } ?: return false
        val cards = (resultsAdapter.get(index) as ListRow).adapter
        if (cards.size() == 0) return false
        val query = landedQuery
        val position = if (first) 0 else lastCard?.resolve(cards.size()) { (cards.get(it) as SearchTile).id } ?: 0

        val target = ListRowPresenter.SelectItemViewHolderTask(position).apply {
            isSmoothScroll = false
            itemTask = object : Presenter.ViewHolderTask() {
                override fun run(holder: Presenter.ViewHolder) {
                    if (landedQuery != query || isHidden || !holder.view.isShown) return
                    if ((activity as? MainActivity)?.isMainPaneOpen() != true) return
                    if (rowFragment.selectedPosition != index) return
                    if (holder.view.findViewById<View>(R.id.card_title) != null) holder.view.requestFocus()
                }
            }
        }
        rowFragment.setSelectedPosition(index, first, target)
        return true
    }

    private fun languageRow(selected: List<String>): ListRow {
        val presenter = LanguageChipPresenter()
        val list = ArrayObjectAdapter(presenter)
        val selectedLabels = ArrayList<String>()
        for (code in AudioLanguageCatalog.supportedCodes) {
            val label = audioLanguageLabel(code)
            val on = selected.any { it.equals(code, ignoreCase = true) }
            if (on) selectedLabels.add(label)
            list.add(SearchLanguageItem(code, label, on))
        }
        val header = AudioFilterHeading.line(
            getString(R.string.search_audio_filter_header),
            selectedLabels,
        )
        return ListRow(HeaderItem(ROW_LANG, header), list)
    }

    private fun tilesRow(tiles: List<SearchTile>, language: String): ListRow {
        val previous = (0 until resultsAdapter.size())
            .mapNotNull { resultsAdapter.get(it) as? ListRow }
            .firstOrNull { it.headerItem?.id == ROW_RESULTS }
        val list = previous?.adapter as? ArrayObjectAdapter ?: ArrayObjectAdapter(SearchCardPresenter())
        list.setItems(tiles, SearchTileDiff)
        val header = SearchResultsLanguage.line(
            SearchResultsHeading.line(
                getString(R.string.search_results_header),
                lastSubmittedQuery.orEmpty(),
                tiles.size,
            ),
            language,
        )
        title = SearchScreenTitle.line(
            getString(R.string.app_name),
            header,
            lastSubmittedQuery.orEmpty(),
        )
        return ListRow(
            HeaderItem(
                ROW_RESULTS,
                SearchEighthTitle.line(
                    SearchSeventhTitle.line(
                        SearchSixthTitle.line(
                            SearchFifthTitle.line(
                                SearchFourthTitle.line(
                                    SearchThirdTitle.line(
                                        SearchSecondTitle.line(
                                            SearchFirstTitle.line(header, tiles.firstOrNull()?.displayTitle.orEmpty()),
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

    private fun addStatusRow(text: String) {
        resultsAdapter.add(statusRow(text))
    }

    private fun statusRow(text: String, header: String? = null): ListRow {
        val presenter = simpleTextPresenter()
        val list = ArrayObjectAdapter(presenter)
        list.add(text)
        return ListRow(HeaderItem(ROW_STATUS, header.orEmpty()), list)
    }

    private fun appendSuggestionsRow(suggestions: List<String>) {
        removeSuggestionsRow()
        if (suggestions.isNotEmpty()) resultsAdapter.add(suggestionsRow(suggestions))
    }

    private fun suggestionsRow(suggestions: List<String>): ListRow {
        val presenter = object : Presenter() {
            override fun onCreateViewHolder(parent: ViewGroup): ViewHolder {
                return ViewHolder(ChipWrapLayout(parent.context))
            }

            override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
                val wrap = viewHolder.view as ChipWrapLayout
                wrap.removeAllViews()
                val queries = (item as? RecentQueryList)?.queries.orEmpty()
                for (query in queries) {
                    val chip = LayoutInflater.from(wrap.context)
                        .inflate(R.layout.item_chip, wrap, false) as android.widget.TextView
                    chip.text = query
                    chip.setOnClickListener { submitSuggestion(query) }
                    wrap.addView(chip)
                }
                if (queries.isNotEmpty()) {
                    val clear = LayoutInflater.from(wrap.context)
                        .inflate(R.layout.item_chip, wrap, false) as android.widget.TextView
                    clear.text = ClearChipLabel.line(
                        wrap.context.getString(R.string.recent_clear),
                        queries.size,
                    )
                    clear.setOnClickListener {
                        viewLifecycleOwner.lifecycleScope.launch {
                            app.recentSearchesRepository.clear()
                            if (isAdded) removeSuggestionsRow()
                        }
                    }
                    wrap.addView(clear)
                }
            }

            override fun onUnbindViewHolder(viewHolder: ViewHolder) {
                (viewHolder.view as ChipWrapLayout).removeAllViews()
            }
        }
        val list = ArrayObjectAdapter(presenter)
        list.add(RecentQueryList(suggestions))
        val header = SearchSecondQuery.line(
            SearchRecentQuery.line(
                RecentHeading.line(
                    getString(R.string.search_suggestions_header),
                    suggestions.size,
                ),
                suggestions.firstOrNull().orEmpty(),
            ),
            suggestions.getOrNull(1).orEmpty(),
        )
        return ListRow(HeaderItem(ROW_SUGGEST, header), list)
    }

    private fun submitSuggestion(raw: String) {
        val query = SearchRowActivation.suggestionQuery(raw, ROW_SUGGEST, ROW_SUGGEST)
            ?: return
        if (!gateOpen) {
            requestGate()
            return
        }
        lastSubmittedQuery = query
        applySearchQuery(query, true)
    }

    private fun removeSuggestionsRow() {
        for (i in resultsAdapter.size() - 1 downTo 0) {
            val row = resultsAdapter.get(i) as? ListRow ?: continue
            if (row.headerItem.id == ROW_SUGGEST) {
                resultsAdapter.removeItems(i, 1)
            }
        }
    }

    private fun audioLanguageLabel(code: String): String = when (code) {
        "ru" -> getString(R.string.lang_name_ru)
        "en" -> getString(R.string.lang_name_en)
        "uk" -> getString(R.string.lang_name_uk)
        "de" -> getString(R.string.lang_name_de)
        "fr" -> getString(R.string.lang_name_fr)
        "es" -> getString(R.string.lang_name_es)
        "it" -> getString(R.string.lang_name_it)
        "ja" -> getString(R.string.lang_name_ja)
        "ko" -> getString(R.string.lang_name_ko)
        "zh" -> getString(R.string.lang_name_zh)
        else -> code
    }

    private fun simpleTextPresenter() = object : Presenter() {
        override fun onCreateViewHolder(parent: android.view.ViewGroup): ViewHolder {
            val tv = android.widget.TextView(parent.context).apply {
                isFocusable = true
                setPadding(48, 24, 48, 24)
                textSize = 18f
            }
            return ViewHolder(tv)
        }

        override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
            (viewHolder.view as android.widget.TextView).text = item as String
        }

        override fun onUnbindViewHolder(viewHolder: ViewHolder) {}
    }

    fun openSignIn() {
        (activity as? MainActivity)?.openRuTrackerSignIn()
    }

    private fun showSearchError(
        message: String,
        action: String,
        tag: String,
        retries: Boolean,
        hint: String? = null,
        showSettings: Boolean = false,
    ) {
        val activity = activity as? MainActivity ?: return
        if (errorTag == tag) return
        errorTag = tag
        activity.showErrorOverlay(
            ErrorStateFragment.newInstance(
                message = message,
                primaryActionLabel = action,
                primaryRetriesHealth = retries,
                hint = hint,
                showSettings = showSettings,
                requestKey = searchErrorKey,
            ),
            tag,
        )
    }

    private fun requestGate() {
        dismissedGate = false
        if (viaNode) runNodeGate(app.nodeRepository.status.value)
    }

    private fun runNodeGate(status: NodeStatus) {
        if (!viaNode) return
        val activity = activity as? MainActivity ?: return
        when (status) {
            NodeStatus.Checking,
            NodeStatus.Unknown,
            -> {
                gateOpen = false
                applyGateUi()
            }
            NodeStatus.Unreachable -> {
                gateOpen = false
                applyGateUi()
                showGateError(
                    activity,
                    getString(R.string.error_node_unavailable),
                    getString(R.string.action_retry),
                    "err_node",
                )
            }
            NodeStatus.RutrackerUnreachable -> {
                gateOpen = false
                applyGateUi()
                showGateError(
                    activity,
                    getString(R.string.node_upstream),
                    getString(R.string.action_retry),
                    "err_rt",
                )
            }
            NodeStatus.AuthRequired -> {
                gateOpen = false
                applyGateUi()
                showGateError(
                    activity,
                    getString(R.string.error_sign_in_required),
                    getString(R.string.action_ok),
                    "err_auth",
                    primaryRetriesHealth = false,
                )
            }
            NodeStatus.Reachable,
            NodeStatus.Degraded,
            -> {
                gateOpen = true
                dismissedGate = false
                if (errorTag in setOf("err_node", "err_rt", "err_auth")) {
                    activity.popOverlay(notifyDismiss = false)
                    errorTag = null
                }
                applyGateUi()
                view?.post {
                    tryRunPendingQuery()
                    if (pendingQuery() == null && lastSubmittedQuery == null) {
                        focusSearchBar()
                    }
                }
            }
        }
    }

    private fun applyGateUi() {
        view?.post {
            val bar = findSearchBar(view) ?: return@post
            prepareSearchField(bar)
            findSearchEditor(bar)?.isEnabled = gateOpen
        }
    }

    private fun showGateError(
        activity: MainActivity,
        message: String,
        action: String,
        tag: String,
        primaryRetriesHealth: Boolean = true,
    ) {
        if (dismissedGate || errorTag == tag) return
        errorTag = tag
        activity.showErrorOverlay(
            ErrorStateFragment.newInstance(
                message, action, primaryRetriesHealth,
                hint = getString(if (tag == "err_node") R.string.node_retry_hint else R.string.node_upstream_hint),
                showSettings = true,
                requestKey = searchErrorKey,
            ),
            tag,
        )
    }

    private fun applySearchQuery(query: String, submit: Boolean) {
        if (applyingQuery) return
        applyingQuery = true
        try {
            val bar = findSearchBar(view)
            val editor = bar?.let { findSearchEditor(it) }
            val cursor = editor?.takeIf { it.text.toString() == query }?.selectionEnd
            setSearchQuery(query, submit)
            if (editor != null && editor.text.toString() == query) {
                bar.placeCursor(cursor?.takeIf { it in 0..query.length } ?: query.length)
            }
        } finally {
            applyingQuery = false
        }
    }

    private fun disarmSearchUntilEntered() {
        val bar = findSearchBar(view) ?: return
        prepareSearchField(bar)
        syncSearchKeyboard()
        if ((activity as? MainActivity)?.isMainPaneOpen() == true) return
        view?.clearFocus()
    }

    private fun focusSearchBar() {
        if (!gateOpen) return
        view?.post {
            if (!isAdded || isHidden) return@post
            val bar = findSearchBar(view) ?: return@post
            prepareSearchField(bar)
            if ((activity as? MainActivity)?.isMainPaneOpen() != true) return@post
            val editor = findSearchEditor(bar) ?: return@post
            editor.isEnabled = true
            editor.isFocusable = true
            editor.isFocusableInTouchMode = true
            if (!editor.requestFocus()) return@post
            hideSystemIme(editor)
            syncSearchKeyboard()
        }
    }

    private fun prepareSearchField(bar: SearchBar) {
        val open = (activity as? MainActivity)?.isMainPaneOpen() == true
        bar.isFocusable = false
        bar.isFocusableInTouchMode = false
        bar.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        bar.findViewById<View>(androidx.leanback.R.id.lb_search_bar_speech_orb)?.apply {
            isFocusable = false
            isFocusableInTouchMode = false
            clearFocus()
        }
        findSearchEditor(bar)?.apply {

            showSoftInputOnFocus = false
            setOnKeyListener { view, keyCode, event ->
                if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener false
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT -> {

                        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && (selectionStart != 0 || selectionEnd != 0)) {
                            return@setOnKeyListener false
                        }
                        this@TvSearchFragment.view?.findViewById<View>(R.id.search_qr_shortcut)?.requestFocus() == true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (event.repeatCount != 0) return@setOnKeyListener true
                        val first = keyboard?.findViewById<View>(R.id.search_suggestion_first)
                        val english = keyboard?.findViewById<View>(R.id.search_lang_en)
                        val target = if (first != null && first.isShown) first else english
                            ?: return@setOnKeyListener false
                        target.isShown && target.requestFocus()
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_NUMPAD_ENTER,
                    KeyEvent.KEYCODE_BUTTON_A,
                    KeyEvent.KEYCODE_BUTTON_SELECT,
                    -> {
                        if (event.repeatCount == 0) submitFromKeyboard(view as EditText)
                        true
                    }
                    else -> false
                }
            }
            isFocusable = open
            isFocusableInTouchMode = open
            if (!open) clearFocus()
        }
    }

    private fun ensureKeyboard(root: View) {
        if (keyboard != null) return
        val frame = root as? FrameLayout ?: return
        val board = SearchKeyboardView(requireContext())
        board.onPhone = { phone?.show() }
        board.onKey = { onSearchKey(it) }
        board.onSuggestion = { fillFromSuggestion(it) }
        board.onCollapse = { collapseKeyboard() }
        frame.addView(
            board,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ).apply {
                topMargin = resources.getDimensionPixelSize(R.dimen.search_header_height)
            },
        )
        keyboard = board
    }

    private fun syncSearchKeyboard() {
        val board = keyboard ?: return
        val open = (activity as? MainActivity)?.isMainPaneOpen() == true
        val focus = view?.findFocus()
        val editor = findSearchBar(view)?.let { findSearchEditor(it) }
        val onBoard = board.keepsVisible() || (focus != null && isDescendant(board, focus))
        val onEditor = editor != null && focus === editor
        board.visibility = if (open && (onBoard || onEditor)) View.VISIBLE else View.GONE
    }

    private fun onSearchKey(key: SearchKey) {
        val bar = findSearchBar(view) ?: return
        val editor = findSearchEditor(bar) ?: return
        when (key) {
            SearchKey.Submit -> submitFromKeyboard(editor)
            SearchKey.Backspace, SearchKey.Clear, is SearchKey.Glyph -> {
                val current = editor.text?.toString().orEmpty()
                val edit = SearchInputLanguageSwitch.apply(current, editor.selectionStart, editor.selectionEnd, key)
                    ?: return
                editor.setText(edit.text)
                bar.placeCursor(edit.cursor)
                refreshSuggestionStrip()
            }
        }
    }

    private fun fillFromSuggestion(suggestion: String) {
        val bar = findSearchBar(view) ?: return
        val editor = findSearchEditor(bar) ?: return
        editor.setText(suggestion)
        bar.placeCursor(suggestion.length)
        refreshSuggestionStrip()
    }

    private fun refreshSuggestionStrip() {
        val board = keyboard ?: return
        if (!isAdded) return
        val query = findSearchBar(view)?.let { findSearchEditor(it) }?.text?.toString().orEmpty()
        board.setSuggestions(SearchSuggestionRank.rank(query, viewModel.recentQueries.value))
    }

    private fun acceptPhoneInput(): Boolean {
        val main = activity as? MainActivity ?: return false
        if (!isResumed || !isVisible || !gateOpen || applyingQuery ||
            parentFragmentManager.findFragmentById(R.id.content_frame) !== this
        ) return false

        if (errorTag == "err_nothing" && parentFragmentManager.findFragmentById(R.id.overlay_frame)?.tag == errorTag) {
            main.popOverlay(notifyDismiss = false)
            errorTag = null
        }
        if (main.findViewById<View>(R.id.overlay_frame).isShown || errorTag != null) return false
        if (!main.isMainPaneOpen()) main.enterMainFromSidebar()
        return main.isMainPaneOpen()
    }

    private fun submitFromPhone(query: String): Boolean {
        if (!acceptPhoneInput()) return false
        lastSubmittedQuery = query
        applySearchQuery(query, true)
        return true
    }

    private fun submitFromKeyboard(editor: EditText) {
        val query = editor.text?.toString()?.trim().orEmpty()
        if (query.isEmpty()) return
        if (!gateOpen) {
            requestGate()
            return
        }
        lastSubmittedQuery = query
        applySearchQuery(query, true)
    }

    private fun hideSystemIme(editor: View) {
        val imm = context?.getSystemService(InputMethodManager::class.java) ?: return
        imm.hideSoftInputFromWindow(editor.windowToken, 0)
        editor.post { imm.hideSoftInputFromWindow(editor.windowToken, 0) }
    }

    private fun isDescendant(parent: View, child: View): Boolean {
        var current: View? = child
        while (current != null) {
            if (current === parent) return true
            current = current.parent as? View
        }
        return false
    }

    private fun findSearchEditor(bar: SearchBar): EditText? =
        bar.findViewById(androidx.leanback.R.id.lb_search_text_editor)

    private fun findSearchBar(root: View?): PinnedSearchBar? =
        root?.findViewById(androidx.leanback.R.id.lb_search_bar)

    companion object {
        private const val ROW_LANG = 10L
        private const val ROW_STATUS = 11L
        private const val ROW_SUGGEST = 12L
        private const val ROW_RESULTS = 20L

        @Volatile
        private var pendingQuery: String? = null

        fun setPendingQuery(query: String) {
            pendingQuery = query
        }

        fun peekPendingQuery(): String? = pendingQuery

        private fun pendingQuery(): String? = pendingQuery

        private fun clearPendingQuery() {
            pendingQuery = null
        }
    }
}

private class RecentQueryList(val queries: List<String>)

private class LanguageChipPresenter : Presenter() {
    override fun onCreateViewHolder(parent: android.view.ViewGroup): ViewHolder {
        val tv = LayoutInflater.from(parent.context).inflate(R.layout.item_chip, parent, false) as android.widget.TextView
        return ViewHolder(tv)
    }

    override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
        val lang = item as SearchLanguageItem
        val tv = viewHolder.view as android.widget.TextView
        tv.isSelected = lang.selected
        tv.text = SearchLanguageChip.line(lang.label, tv.context.getString(R.string.settings_toggle_on), lang.selected)
    }

    override fun onUnbindViewHolder(viewHolder: ViewHolder) {}
}
