package org.tvtorrentplayer.tv.data

import org.tvtorrentplayer.tv.diagnostic
import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.tvtorrentplayer.tv.auth.TvAuthPrompt
import org.tvtorrentplayer.tv.cloudflare.CfClearanceStore
import org.tvtorrentplayer.tv.cloudflare.EmptySearchHtml
import org.tvtorrentplayer.tv.cloudflare.RuTrackerDirectFetch
import org.tvtorrentplayer.tv.cloudflare.RuTrackerDirectFetchResult
import org.tvtorrentplayer.tv.cloudflare.classifyEmptySearchHtml
import org.tvtorrentplayer.tv.codec.CodecCapabilitiesStore
import org.tvtorrentplayer.tv.model.NodeStatus
import android.util.Log
import org.tvtorrentplayer.tv.network.ApiCallResult
import org.tvtorrentplayer.tv.network.NodeApi
import org.tvtorrentplayer.tv.network.NodeUrlBuilder
import org.tvtorrentplayer.tv.network.ParseSearchResponse
import org.tvtorrentplayer.tv.network.ParseSearchResultInput
import org.tvtorrentplayer.tv.parse.KnowledgeApply
import org.tvtorrentplayer.tv.parse.ParseJson
import org.tvtorrentplayer.tv.parse.ParseKnowledgeStore
import org.tvtorrentplayer.tv.parse.ParseModelClient
import org.tvtorrentplayer.tv.parse.ParseModelProvider
import org.tvtorrentplayer.tv.parse.ParseRefinement
import org.tvtorrentplayer.tv.playback.FindAnotherQueryBuilder
import org.tvtorrentplayer.tv.search.FilmGroupKey
import org.tvtorrentplayer.tv.search.FilmGrouping
import org.tvtorrentplayer.tv.network.SearchResultItem
import org.tvtorrentplayer.tv.reachability.ReachabilityClass
import org.tvtorrentplayer.tv.reachability.ReachabilityClassifier
import org.tvtorrentplayer.tv.reachability.RuTrackerFaultException
import org.tvtorrentplayer.tv.reachability.TvSearchFaultStore
import org.tvtorrentplayer.tv.rutracker.OfficialRuTrackerProxy
import org.tvtorrentplayer.tv.rutracker.RuTrackerHeadersProvider
import org.tvtorrentplayer.tv.rutracker.RuTrackerHtmlParser
import org.tvtorrentplayer.tv.rutracker.CurrentYearForum
import org.tvtorrentplayer.tv.rutracker.MenuSectionForum
import org.tvtorrentplayer.tv.rutracker.PopularFilmsForum
import org.tvtorrentplayer.tv.rutracker.RuTrackerHttpClient
import org.tvtorrentplayer.tv.rutracker.RuTrackerHttpException
import org.tvtorrentplayer.tv.search.SearchFilterPipeline
import org.tvtorrentplayer.tv.search.NewFilmsPage
import org.tvtorrentplayer.tv.search.NewFilmsResult
import org.tvtorrentplayer.tv.search.SearchTile
import org.tvtorrentplayer.tv.search.SearchUiState
import org.tvtorrentplayer.tv.searchparse.SearchParseAlgo
import org.tvtorrentplayer.tv.ui.newfilms.NewFilmsCache
import org.tvtorrentplayer.tv.ui.newfilms.NewFilmsFreshness
import org.tvtorrentplayer.tv.ui.newfilms.NewFilmsList
import org.tvtorrentplayer.tv.ui.section.MenuSectionCache
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class SearchRepository(
    private val appContext: Context,
    private val nodeRepository: NodeRepository,
    private val settingsRepository: SettingsRepository,
    private val recentSearchesRepository: RecentSearchesRepository,
    private val nodeApi: NodeApi,
    private val codecStore: CodecCapabilitiesStore,
    private val headersProvider: RuTrackerHeadersProvider,
    private val cfClearanceStore: CfClearanceStore,
) {
    private val _uiState = MutableStateFlow<SearchUiState>(SearchUiState.Idle)
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private val _authPrompts = MutableSharedFlow<TvAuthPrompt>(extraBufferCapacity = 1)
    val authPrompts: SharedFlow<TvAuthPrompt> = _authPrompts.asSharedFlow()

    private val popularCache = PopularFilmsCache(File(appContext.filesDir, "popular-films.list"))
    private val newFilmsCache = NewFilmsCache(File(appContext.filesDir, "new-films"))
    private val menuSectionCache = MenuSectionCache(File(appContext.filesDir, "menu-sections"))

    private val filmsByYear = ConcurrentHashMap<Int, Pair<String, NewFilmsResult.Ready>>()
    private val yearGate = ConcurrentHashMap<Int, Mutex>()

    private val sectionsByKey = ConcurrentHashMap<String, Pair<String, NewFilmsResult.Ready>>()
    private val sectionGates = ConcurrentHashMap<String, Mutex>()

    private val searchGeneration = AtomicInteger(0)
    private val parseModelClient = ParseModelClient()
    private var lastQuery: String = ""
    private var lastMutable: List<SearchFilterPipeline.MutableRelease> = emptyList()
    private var lastSuggestions: List<String> = emptyList()

    suspend fun runSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _uiState.value = SearchUiState.Idle
            return
        }
        lastQuery = trimmed
        val settings = settingsRepository.settings.first()
        if (settings.searchViaHomeNode) {
            runSearchViaHomeNode(trimmed, settings)
        } else {
            runSearchTvDirect(trimmed, settings)
        }
    }

    private suspend fun runSearchTvDirect(query: String, settings: AppSettings) {
        val generation = searchGeneration.incrementAndGet()
        _uiState.value = SearchUiState.Loading
        try {
            withContext(Dispatchers.IO) {
                TvSearchFaultStore.maybeThrow(appContext)
                val baseClient =
                    OkHttpClient.Builder()
                        .connectTimeout(20, TimeUnit.SECONDS)
                        .readTimeout(20, TimeUnit.SECONDS)
                        .build()
                val httpClient =
                    OfficialRuTrackerProxy.maybeWrapClient(
                        baseClient,
                        officialProxyEnabled = settings.officialProxyEnabled,
                        systemVpnActive = OfficialRuTrackerProxy.systemVpnActive(appContext),
                        appContext = appContext,
                    )
                val rutracker = buildRuTrackerClient(httpClient)
                val html =
                    fetchSearchHtmlTvDirect(rutracker, query)
                        ?: return@withContext
                val page = RuTrackerHtmlParser.parseSearchPage(html)
                if (page.rows.isEmpty()) {
                    val kind = classifyEmptySearchHtml(html)
                    diagnostic {
                        Log.d(
                            TAG,
                            "TV-direct empty rows htmlLen=${html.length} kind=$kind " +
                                "hl-tr=${html.contains("hl-tr")} " +
                                "authish=${html.contains("login_username")} title=${
                                    Regex("<title>(.*?)</title>", RegexOption.IGNORE_CASE)
                                        .find(html)?.groupValues?.getOrNull(1)?.take(80)
                                }",
                        )
                    }
                    when (kind) {
                        EmptySearchHtml.Auth -> {
                            _uiState.value = SearchUiState.Error(
                                "RUTRACKER_AUTH_REQUIRED",
                                "",
                                retryable = false,
                            )
                            _authPrompts.tryEmit(TvAuthPrompt.SignIn)
                        }
                        EmptySearchHtml.Clearance -> {
                            cfClearanceStore.clear()
                            _authPrompts.tryEmit(TvAuthPrompt.CloudflareClearance)
                            _uiState.value = SearchUiState.Error(
                                "RUTRACKER_CLOUDFLARE",
                                "",
                                retryable = true,
                            )
                        }
                        EmptySearchHtml.Unavailable -> {
                            _uiState.value = SearchUiState.Error(
                                "RUTRACKER_UNAVAILABLE",
                                "",
                                retryable = true,
                            )
                        }
                        EmptySearchHtml.NothingFound -> {
                            _uiState.value = SearchUiState.Error(
                                "NOTHING_FOUND",
                                "",
                                retryable = false,
                                isNothingFound = true,
                            )
                        }
                    }
                    return@withContext
                }
                recentSearchesRepository.addQuery(query)
                val recent = recentSearchesRepository.recentQueries.first()
                lastSuggestions = recent
                val mutable = page.rows.map { row ->
                    val url = buildTopicUrl(row.topicId)
                    val titleRaw = if (row.tags.isNotBlank()) "${row.title} ${row.tags}" else row.title
                    val item =
                        SearchResultItem(
                            url = url,
                            titleRaw = titleRaw,
                            forumId = row.forumId.toIntOrNull(),
                            sizeBytes = row.sizeBytes,
                            seeders = row.seeds ?: 0,
                            leechers = row.leeches ?: 0,
                            qualityTags = emptyList(),
                        )
                    val parsed = SearchParseAlgo.parseRow(titleRaw, url)
                    SearchFilterPipeline.MutableRelease(item, record = null).apply {
                        filmKey = parsed.filmKey
                        parseTitles = parsed.titles
                        parseYear = parsed.year
                        parseQualityTags = parsed.qualityTags
                    }
                }
                lastMutable = mutable
                if (generation != searchGeneration.get()) return@withContext
                applyStoredKnowledge(mutable)
                val modelOn = settings.parseModelProvider != ParseModelProvider.OFF
                publishFiltered(
                    settings.minSeeders,
                    settings.audioLanguageCodes,
                    normalizing = modelOn,
                )
                if (!modelOn || generation != searchGeneration.get()) return@withContext
                val note = refineWithModel(query, settings)
                if (generation != searchGeneration.get()) return@withContext
                publishFiltered(
                    settings.minSeeders,
                    settings.audioLanguageCodes,
                    normalizing = false,
                    statusLine = note,
                )
            }
        } catch (fault: RuTrackerFaultException) {
            mapTvDirectFailure(fault, fault.httpStatus, fault.body)
        } catch (http: RuTrackerHttpException) {
            mapTvDirectFailure(http, http.httpStatus, http.body)
        } catch (io: java.io.IOException) {
            mapTvDirectFailure(io)
        } catch (t: Throwable) {
            mapTvDirectFailure(t)
        }
    }

    private fun mapTvDirectFailure(
        throwable: Throwable,
        httpStatus: Int = 0,
        body: String = "",
    ) {
        val fromHttp = ReachabilityClassifier.classifyHttp(httpStatus, body)
        val clazz =
            fromHttp
                ?: (throwable as? RuTrackerFaultException)?.reachability
                ?: ReachabilityClassifier.classify(throwable, body, httpStatus.takeIf { it > 0 })
        diagnostic { Log.d(TAG, "TV-direct search failed: $clazz") }
        _uiState.value = SearchUiState.Error(
            code = if (clazz == ReachabilityClass.TIMEOUT) "UPSTREAM_TIMEOUT" else "RUTRACKER_UNAVAILABLE",
            message = "",
            retryable = true,
        )
    }

    private suspend fun runSearchViaHomeNode(query: String, settings: AppSettings) {
        val status = nodeRepository.status.value
        when (status) {
            NodeStatus.Reachable,
            NodeStatus.Degraded,
            -> Unit
            NodeStatus.AuthRequired -> {
                _uiState.value = SearchUiState.Error(
                    "RUTRACKER_AUTH_REQUIRED",
                    "",
                    retryable = false,
                )
                return
            }
            NodeStatus.RutrackerUnreachable -> {
                _uiState.value = SearchUiState.Error(
                    "RUTRACKER_UNAVAILABLE",
                    "",
                    retryable = true,
                )
                return
            }
            else -> {
                _uiState.value = SearchUiState.Error(
                    "NODE_UNREACHABLE",
                    "",
                    retryable = true,
                )
                return
            }
        }

        val baseUrl = nodeRepository.configuredBaseUrl.value
            ?: settings.lastWorkingNodeBaseUrl.takeIf { it.isNotBlank() }
        if (baseUrl.isNullOrBlank()) {
            _uiState.value = SearchUiState.Error("NODE_UNREACHABLE", "", retryable = true)
            return
        }

        _uiState.value = SearchUiState.Loading

        when (val searchResult = nodeApi.search(baseUrl, query, page = 1)) {
            is ApiCallResult.Err -> {
                mapSearchFailure(searchResult.failure)
                return
            }
            is ApiCallResult.Ok -> {
                val response = searchResult.data
                if (response.results.isEmpty()) {
                    _uiState.value = SearchUiState.Error(
                        "NOTHING_FOUND",
                        "",
                        retryable = false,
                        isNothingFound = true,
                    )
                    return
                }
                recentSearchesRepository.addQuery(query)
                val recent = recentSearchesRepository.recentQueries.first()
                lastSuggestions = recent

                val mutable = response.results.map {
                    SearchFilterPipeline.MutableRelease(it, record = it.record)
                }
                lastMutable = mutable

                runParseSearchAndAttach(baseUrl, query, mutable, forceRefresh = false)

                publishFiltered(settings.minSeeders, settings.audioLanguageCodes, normalizing = false)

                val missingUrls = mutable.filter { it.record == null }.map { it.item.url }
                if (missingUrls.isNotEmpty()) {
                    publishFiltered(
                        settings.minSeeders,
                        settings.audioLanguageCodes,
                        normalizing = true,
                        statusLine = null,
                    )
                    normalizeInChunks(baseUrl, mutable, missingUrls, settings)
                }
            }
        }
    }

    private suspend fun normalizeInChunks(
        baseUrl: String,
        mutable: List<SearchFilterPipeline.MutableRelease>,
        urls: List<String>,
        settings: org.tvtorrentplayer.tv.data.AppSettings,
    ) {
        val chunks = urls.chunked(50)
        for ((index, chunk) in chunks.withIndex()) {
            val status = getStringNormalizeProgress(index + 1, chunks.size)
            publishFiltered(
                settings.minSeeders,
                settings.audioLanguageCodes,
                normalizing = true,
                statusLine = status,
            )
            when (val result = nodeApi.normalize(baseUrl, chunk, forceRefresh = false)) {
                is ApiCallResult.Err -> {

                    publishFiltered(
                        settings.minSeeders,
                        settings.audioLanguageCodes,
                        normalizing = false,
                        statusLine = result.failure.message.takeIf { it.isNotBlank() },
                    )
                    return
                }
                is ApiCallResult.Ok -> {
                    val map = result.data.items.associate { item ->
                        item.url to (item.record to item.error)
                    }
                    SearchFilterPipeline.mergeItems(mutable, map)
                    lastMutable = mutable
                    publishFiltered(
                        settings.minSeeders,
                        settings.audioLanguageCodes,
                        normalizing = index < chunks.size - 1,
                        statusLine = if (index < chunks.size - 1) status else null,
                    )
                }
            }
        }
    }

    private fun getStringNormalizeProgress(current: Int, total: Int): String? =
        if (total <= 1) null else "$current/$total"

    suspend fun refilterFromSettings() {
        val settings = settingsRepository.settings.first()
        if (lastMutable.isEmpty()) return
        publishFiltered(settings.minSeeders, settings.audioLanguageCodes, normalizing = false)
    }

    suspend fun toggleAudioLanguage(code: String) {
        val settings = settingsRepository.settings.first()
        val codes = settings.audioLanguageCodes.toMutableList()
        val lower = code.lowercase()
        if (lower in codes.map { it.lowercase() }) {
            codes.removeAll { it.equals(lower, ignoreCase = true) }
        } else {
            codes.add(lower)
        }
        if (codes.isEmpty()) codes.add("en")
        settingsRepository.setAudioLanguages(codes)
        refilterFromSettings()
    }

    fun updateQuerySuggestions(prefix: String, recent: List<String>) {
        val matches = recentSearchesRepository.prefixMatches(prefix, recent)
        val state = _uiState.value
        if (state is SearchUiState.Results && state.query == lastQuery) {
            _uiState.value = state.copy(suggestions = matches)
        } else if (state is SearchUiState.Idle || state is SearchUiState.Loading) {
            lastSuggestions = matches
        }
    }

    fun suggestionListFor(prefix: String, recent: List<String>): List<String> =
        recentSearchesRepository.prefixMatches(prefix, recent)

    private suspend fun publishFiltered(
        minSeeders: Int,
        audioLangs: List<String>,
        normalizing: Boolean,
        statusLine: String? = null,
    ) = withContext(Dispatchers.Default) {
        codecStore.getOrProbe()
        val quality = settingsRepository.settings.first().releaseQuality
        val filtered = SearchFilterPipeline.applyPipeline(
            lastMutable,
            audioLangs,
            minSeeders,
            codecStore,
            quality,
        )
        _uiState.value = SearchUiState.Results(
            query = lastQuery,
            tiles = filtered.tiles,
            normalizing = normalizing,
            normalizeStatus = statusLine,
            suggestions = lastSuggestions,
            hiddenLargeReleases = filtered.hiddenLargeReleases,
        )
    }

    private fun mapSearchFailure(failure: org.tvtorrentplayer.tv.network.ApiFailure) {
        _uiState.value = SearchUiState.Error(
            code = failure.code,
            message = failure.message,
            retryable = failure.retryable,
        )
    }

    suspend fun findFilmForContinueWatching(cleanTitle: String, year: Int?): FilmSearchResult {
        val query = FindAnotherQueryBuilder.build(cleanTitle, null, null, year)
            ?: return FilmSearchResult.NothingFound

        val settings = settingsRepository.settings.first()
        if (!settings.searchViaHomeNode) {
            return findFilmTvDirect(cleanTitle, year, query, settings)
        }

        val status = nodeRepository.status.value
        when (status) {
            NodeStatus.Reachable,
            NodeStatus.Degraded,
            -> Unit
            NodeStatus.AuthRequired -> return FilmSearchResult.UpstreamError("RUTRACKER_AUTH_REQUIRED", false)
            NodeStatus.RutrackerUnreachable ->
                return FilmSearchResult.UpstreamError("RUTRACKER_UNAVAILABLE", true)
            else -> return FilmSearchResult.NodeDown
        }

        val baseUrl = nodeRepository.configuredBaseUrl.value
            ?: settings.lastWorkingNodeBaseUrl.takeIf { it.isNotBlank() }
        if (baseUrl.isNullOrBlank()) {
            return FilmSearchResult.NodeDown
        }

        return withContext(Dispatchers.Default) {
            when (val searchResult = nodeApi.search(baseUrl, query, page = 1)) {
                is ApiCallResult.Err -> {
                    if (searchResult.failure.code == "NODE_UNREACHABLE") {
                        FilmSearchResult.NodeDown
                    } else {
                        FilmSearchResult.UpstreamError(
                            searchResult.failure.code,
                            searchResult.failure.retryable,
                        )
                    }
                }
                is ApiCallResult.Ok -> {
                    if (searchResult.data.results.isEmpty()) {
                        return@withContext FilmSearchResult.NothingFound
                    }
                    val mutable = searchResult.data.results.map {
                        SearchFilterPipeline.MutableRelease(it, record = it.record)
                    }
                    runParseSearchAndAttach(baseUrl, query, mutable, forceRefresh = false)
                    val missingUrls = mutable.filter { it.record == null }.map { it.item.url }
                    if (missingUrls.isNotEmpty()) {
                        normalizeChunkHeadless(baseUrl, mutable, missingUrls)
                    }
                    codecStore.getOrProbe()
                    val tiles = SearchFilterPipeline.applyPipeline(
                        mutable,
                        settings.audioLanguageCodes,
                        settings.minSeeders,
                        codecStore,
                        settings.releaseQuality,
                    ).tiles
                    val picked = pickTileForFilm(tiles, cleanTitle, year)
                        ?: return@withContext FilmSearchResult.NothingFound
                    FilmSearchResult.Success(picked)
                }
            }
        }
    }

    private suspend fun normalizeChunkHeadless(
        baseUrl: String,
        mutable: List<SearchFilterPipeline.MutableRelease>,
        urls: List<String>,
    ) {
        for (chunk in urls.chunked(50)) {
            when (val result = nodeApi.normalize(baseUrl, chunk, forceRefresh = false)) {
                is ApiCallResult.Err -> return
                is ApiCallResult.Ok -> {
                    val map = result.data.items.associate { item ->
                        item.url to (item.record to item.error)
                    }
                    SearchFilterPipeline.mergeItems(mutable, map)
                }
            }
        }
    }

    private suspend fun runParseSearchAndAttach(
        baseUrl: String,
        query: String,
        mutable: List<SearchFilterPipeline.MutableRelease>,
        forceRefresh: Boolean,
    ) {
        val inputs = mutable.take(50).map { mr ->
            ParseSearchResultInput(
                url = mr.item.url,
                titleRaw = mr.item.titleRaw,
                sizeBytes = mr.item.sizeBytes,
                seeders = mr.item.seeders,
                leechers = mr.item.leechers,
            )
        }
        when (val result = nodeApi.parseSearch(baseUrl, query, inputs, forceRefresh)) {
            is ApiCallResult.Ok -> attachParseRows(mutable, result.data)
            is ApiCallResult.Err -> {
                if (result.failure.code.isNotBlank()) {
                    diagnostic { Log.d(TAG, "parse-search unavailable: ${result.failure.code}") }
                }
            }
        }
    }

    private fun applyStoredKnowledge(releases: List<SearchFilterPipeline.MutableRelease>) {
        val submissions = try {
            val store = ParseKnowledgeStore(appContext)
            try {
                store.all()
            } finally {
                runCatching { store.close() }
            }
        } catch (t: Throwable) {
            diagnostic { Log.w(TAG, "parse knowledge skipped: ${t.javaClass.simpleName}") }
            return
        }
        try {
            KnowledgeApply.apply(releases, submissions)
        } catch (t: Throwable) {
            diagnostic { Log.w(TAG, "parse knowledge skipped: ${t.javaClass.simpleName}") }
        }
    }

    private suspend fun refineWithModel(query: String, settings: AppSettings): String? {
        return try {
            when (settings.parseModelProvider) {
                ParseModelProvider.OFF -> null
                ParseModelProvider.CURSOR_SDK -> {
                    val base = nodeRepository.configuredBaseUrl.value
                        ?: settings.lastWorkingNodeBaseUrl.takeIf { it.isNotBlank() }
                        ?: NodeUrlBuilder.parse(settings.homeNodeAddressRaw)?.baseUrl()
                    if (base.isNullOrBlank()) {
                        return appContext.getString(org.tvtorrentplayer.tv.R.string.model_status_home_node)
                    }
                    val inputs = lastMutable.take(24).map { mr ->
                        ParseSearchResultInput(
                            url = mr.item.url,
                            titleRaw = mr.item.titleRaw,
                            sizeBytes = mr.item.sizeBytes,
                            seeders = mr.item.seeders,
                            leechers = mr.item.leechers,
                        )
                    }
                    when (val result = nodeApi.parseSearch(base, query, inputs, forceRefresh = false, longTimeout = true)) {
                        is ApiCallResult.Ok -> {
                            val rows = result.data.rows.map {
                                org.tvtorrentplayer.tv.parse.LlmFilmRow(
                                    url = it.url,
                                    filmKey = it.filmKey,
                                    titles = it.titles,
                                    year = it.year,
                                    confidence = it.confidence,
                                )
                            }
                            ParseRefinement.apply(lastMutable, rows)
                            null
                        }
                        is ApiCallResult.Err -> appContext.getString(org.tvtorrentplayer.tv.R.string.model_status_unavailable)
                    }
                }
                ParseModelProvider.OPENAI_COMPATIBLE,
                ParseModelProvider.GEMINI,
                -> {
                    val prompt = ParseJson.searchPrompt(
                        query,
                        lastMutable.take(24).map { it.item.url to it.item.titleRaw },
                    )
                    val reply = parseModelClient.complete(
                        settings.parseModelProvider,
                        ParseModelClient.ModelCall(
                            openAiBaseUrl = settings.openAiBaseUrl,
                            openAiApiKey = settings.openAiApiKey,
                            openAiModel = settings.openAiModel,
                            geminiApiKey = settings.geminiApiKey,
                            geminiModelId = settings.geminiModelId,
                        ),
                        prompt,
                    )
                    ParseRefinement.apply(lastMutable, parseModelClient.parseFilmRows(reply))
                    null
                }
            }
        } catch (t: Throwable) {
            diagnostic { Log.w(TAG, "parse model skipped: ${t.javaClass.simpleName}") }
            val missingKey = t.message?.contains("key") == true
            when {
                missingKey && settings.parseModelProvider == ParseModelProvider.OPENAI_COMPATIBLE ->
                    appContext.getString(org.tvtorrentplayer.tv.R.string.model_status_openai_key)
                missingKey && settings.parseModelProvider == ParseModelProvider.GEMINI ->
                    appContext.getString(org.tvtorrentplayer.tv.R.string.model_status_gemini_key)
                else -> appContext.getString(org.tvtorrentplayer.tv.R.string.model_status_unavailable)
            }
        }
    }

    private fun attachParseRows(
        mutable: List<SearchFilterPipeline.MutableRelease>,
        response: ParseSearchResponse,
    ) {
        if (response.rows.isEmpty()) return
        val byUrl = response.rows.associateBy { it.url }
        for (mr in mutable) {
            byUrl[mr.item.url]?.let { row ->
                mr.filmKey = row.filmKey
                mr.parseTitles = row.titles
                mr.parseYear = row.year
                mr.parseQualityTags = row.qualityTags
            }
        }
    }

    private suspend fun findFilmTvDirect(
        cleanTitle: String,
        year: Int?,
        query: String,
        settings: AppSettings,
    ): FilmSearchResult =
        withContext(Dispatchers.Default) {
            try {
                val baseClient =
                    OkHttpClient.Builder()
                        .connectTimeout(20, TimeUnit.SECONDS)
                        .readTimeout(20, TimeUnit.SECONDS)
                        .build()
                val httpClient =
                    OfficialRuTrackerProxy.maybeWrapClient(
                        baseClient,
                        officialProxyEnabled = settings.officialProxyEnabled,
                        systemVpnActive = OfficialRuTrackerProxy.systemVpnActive(appContext),
                        appContext = appContext,
                    )
                val rutracker = buildRuTrackerClient(httpClient)
                val html =
                    fetchSearchHtmlTvDirect(rutracker, query, emitPrompts = false)
                        ?: return@withContext FilmSearchResult.UpstreamError("RUTRACKER_UNAVAILABLE", true)
                val page = RuTrackerHtmlParser.parseSearchPage(html)
                if (page.rows.isEmpty()) {
                    return@withContext FilmSearchResult.NothingFound
                }
                val mutable = page.rows.map { row ->
                    val url = buildTopicUrl(row.topicId)
                    val titleRaw = if (row.tags.isNotBlank()) "${row.title} ${row.tags}" else row.title
                    val item =
                        SearchResultItem(
                            url = url,
                            titleRaw = titleRaw,
                            forumId = row.forumId.toIntOrNull(),
                            sizeBytes = row.sizeBytes,
                            seeders = row.seeds ?: 0,
                            leechers = row.leeches ?: 0,
                        )
                    val parsed = SearchParseAlgo.parseRow(titleRaw, url)
                    SearchFilterPipeline.MutableRelease(item, record = null).apply {
                        filmKey = parsed.filmKey
                        parseTitles = parsed.titles
                        parseYear = parsed.year
                        parseQualityTags = parsed.qualityTags
                    }
                }
                codecStore.getOrProbe()
                val tiles =
                    SearchFilterPipeline.applyPipeline(
                        mutable,
                        settings.audioLanguageCodes,
                        settings.minSeeders,
                        codecStore,
                        settings.releaseQuality,
                    ).tiles
                val picked = pickTileForFilm(tiles, cleanTitle, year)
                    ?: return@withContext FilmSearchResult.NothingFound
                FilmSearchResult.Success(picked)
            } catch (_: Throwable) {
                FilmSearchResult.UpstreamError("RUTRACKER_UNAVAILABLE", true)
            }
        }

    private fun buildTopicUrl(topicId: String): String {
        val base = RuTrackerHttpClient.DEFAULT_FORUM_BASE.trimEnd('/')
        return "$base/viewtopic.php?t=$topicId"
    }

    suspend fun onSignInCompleted() {
        val q = lastQuery
        if ((_uiState.value as? SearchUiState.Error)?.code != "RUTRACKER_AUTH_REQUIRED") return
        _uiState.value = SearchUiState.Idle
        if (q.isNotBlank()) runSearch(q)
    }

    suspend fun onClearanceCompleted() {
        val q = lastQuery
        if (q.isNotBlank()) runSearch(q)
    }

    private fun buildRuTrackerClient(httpClient: OkHttpClient): RuTrackerHttpClient {
        return RuTrackerHttpClient(headersProvider = headersProvider, client = httpClient)
    }

    private suspend fun fetchSearchHtmlTvDirect(
        client: RuTrackerHttpClient,
        query: String,
        emitPrompts: Boolean = true,
        afterClearanceRetry: Boolean = false,
    ): String? {
        val direct = RuTrackerDirectFetch(client)
        val result = direct.fetchSearchHtml(query, clearedOnce = afterClearanceRetry)
        return when (result) {
            is RuTrackerDirectFetchResult.Ok -> result.html
            is RuTrackerDirectFetchResult.NeedSignIn -> {
                if (emitPrompts) {
                    _authPrompts.tryEmit(TvAuthPrompt.SignIn)
                    _uiState.value = SearchUiState.Error(
                        code = "RUTRACKER_AUTH_REQUIRED",
                        message = "",
                        retryable = false,
                    )
                }
                null
            }
            is RuTrackerDirectFetchResult.NeedClearance -> {
                if (emitPrompts) {
                    cfClearanceStore.clear()
                    _authPrompts.tryEmit(TvAuthPrompt.CloudflareClearance)
                    _uiState.value = SearchUiState.Error(
                        code = "RUTRACKER_CLOUDFLARE",
                        message = "",
                        retryable = true,
                    )
                }
                null
            }
            is RuTrackerDirectFetchResult.HttpError ->
                throw RuTrackerHttpException(result.status, result.body)
        }
    }

    fun peekYearFilms(year: Int): NewFilmsResult.Ready? = filmsByYear[year]?.second

    suspend fun warmCachedYearFilms(years: List<Int>) {
        for (year in years) {
            if (peekYearFilms(year) != null) continue
            currentYearFilmsPage(year)
        }
    }

    suspend fun currentYearFilmsPage(year: Int = java.time.Year.now().value): NewFilmsPage {
        val settings = settingsRepository.settings.first()
        val signature = filmsSignature(year, settings)
        val now = System.currentTimeMillis()
        memoryPage(year, signature, now)?.let { return it }
        return gate(year).withLock {
            memoryPage(year, signature, now)?.let { return@withLock it }
            withContext(Dispatchers.IO) {
                val meta = newFilmsCache.readMeta(year) ?: return@withContext NewFilmsPage(null, true)
                val listed = newFilmsCache.readParsed(year, meta.fetchedAtMs)
                    ?.let { NewFilmsList.decode(year, meta.fetchedAtMs, it) }
                if (listed != null && listed.tiles.isNotEmpty()) {
                    filmsByYear[year] = signature to listed
                    val age = now - meta.fetchedAtMs
                    diagnostic { Log.i(TAG, "new films list hit year=$year ageMs=$age tiles=${listed.tiles.size}") }
                    return@withContext NewFilmsPage(
                        listed,
                        NewFilmsFreshness.needsNetwork(meta.fetchedAtMs, now),
                    )
                }
                val snapshot = newFilmsCache.read(year) ?: return@withContext NewFilmsPage(null, true)
                val ready = menuYearResult(
                    filmsFromListing(snapshot.html, year, settings, snapshot.fetchedAtMs),
                    year,
                    snapshot.singleYear,
                )
                if (ready !is NewFilmsResult.Ready || ready.tiles.isEmpty()) {
                    return@withContext NewFilmsPage(null, true)
                }
                rememberFilms(year, signature, ready)
                val age = now - snapshot.fetchedAtMs
                diagnostic { Log.i(TAG, "new films disk hit year=$year ageMs=$age tiles=${ready.tiles.size}") }
                NewFilmsPage(ready, NewFilmsFreshness.needsNetwork(snapshot.fetchedAtMs, now))
            }
        }
    }

    suspend fun refreshCurrentYearFilms(year: Int = java.time.Year.now().value): NewFilmsResult {
        val settings = settingsRepository.settings.first()
        val started = System.currentTimeMillis()
        val result = withContext(Dispatchers.IO) {
            try {
                TvSearchFaultStore.maybeThrow(appContext)
                val baseClient = OkHttpClient.Builder()
                    .connectTimeout(20, TimeUnit.SECONDS)
                    .readTimeout(25, TimeUnit.SECONDS)
                    .build()
                val httpClient = OfficialRuTrackerProxy.maybeWrapClient(
                    baseClient,
                    officialProxyEnabled = settings.officialProxyEnabled,
                    systemVpnActive = OfficialRuTrackerProxy.systemVpnActive(appContext),
                    appContext = appContext,
                )
                val client = buildRuTrackerClient(httpClient)
                val cached = newFilmsCache.read(year)
                val found = if (cached != null) {
                    CurrentYearForum.Match(cached.forumId, cached.singleYear)
                } else {
                    val index = fetchForumHtml(client, "index.php") ?: return@withContext NewFilmsResult.Failed("RUTRACKER_UNAVAILABLE")
                    CurrentYearForum.match(index, year)
                        ?: return@withContext NewFilmsResult.SectionMissing(year)
                }
                val listing = fetchForumHtml(client, CurrentYearForum.listingPath(found, year))
                    ?: return@withContext NewFilmsResult.Failed("RUTRACKER_UNAVAILABLE")
                val parsed = menuYearResult(
                    filmsFromListing(listing, year, settings, System.currentTimeMillis()),
                    year,
                    found.singleYear,
                )
                if (parsed is NewFilmsResult.Ready && parsed.tiles.isNotEmpty()) {
                    newFilmsCache.write(year, found.forumId, listing, parsed.fetchedAtMs, found.singleYear)
                    rememberFilms(year, filmsSignature(year, settings), parsed)
                }
                parsed
            } catch (http: RuTrackerHttpException) {
                NewFilmsResult.Failed("HTTP_${http.httpStatus}")
            } catch (_: java.io.IOException) {
                NewFilmsResult.Failed("RUTRACKER_UNAVAILABLE")
            } catch (_: Throwable) {
                NewFilmsResult.Failed("RUTRACKER_UNAVAILABLE")
            }
        }
        val tiles = (result as? NewFilmsResult.Ready)?.tiles?.size ?: -1
        diagnostic { Log.i(TAG, "new films network year=$year tiles=$tiles ms=${System.currentTimeMillis() - started}") }
        return result
    }

    suspend fun popularFilms(show: (List<SearchTile>) -> Unit) {
        val settings = settingsRepository.settings.first()
        val year = java.time.Year.now().value
        val opened = android.os.SystemClock.elapsedRealtime()
        popularCache.load(year, filmsSignature(year, settings), show = { cards ->
            diagnostic { Log.i(TAG, "popular shelf tiles=${cards.size} ms=${android.os.SystemClock.elapsedRealtime() - opened}") }
            show(cards)
        }) {
            val tiles = withContext(Dispatchers.IO) {
                try {
                    TvSearchFaultStore.maybeThrow(appContext)
                    val baseClient = OkHttpClient.Builder()
                        .connectTimeout(20, TimeUnit.SECONDS)
                        .readTimeout(25, TimeUnit.SECONDS)
                        .build()
                    val httpClient = OfficialRuTrackerProxy.maybeWrapClient(
                        baseClient,
                        officialProxyEnabled = settings.officialProxyEnabled,
                        systemVpnActive = OfficialRuTrackerProxy.systemVpnActive(appContext),
                        appContext = appContext,
                    )
                    val client = buildRuTrackerClient(httpClient)
                    val listing = fetchForumHtml(client, PopularFilmsForum.listingPath())
                        ?: return@withContext emptyList()
                    val parsed = filmsFromListing(listing, year, settings, System.currentTimeMillis())
                    (parsed as? NewFilmsResult.Ready)?.tiles.orEmpty()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyList()
                }
            }
            diagnostic { Log.i(TAG, "popular network tiles=${tiles.size} ms=${android.os.SystemClock.elapsedRealtime() - opened}") }
            tiles
        }
    }

    fun peekMenuSection(section: MenuSectionForum.Section): NewFilmsResult.Ready? =
        sectionsByKey[section.key]?.second

    suspend fun warmCachedMenuSections(sections: List<MenuSectionForum.Section>) {
        for (section in sections) {
            if (peekMenuSection(section) != null) continue
            currentMenuSectionPage(section)
        }
    }

    suspend fun currentMenuSectionPage(section: MenuSectionForum.Section): NewFilmsPage {
        val settings = settingsRepository.settings.first()
        val signature = sectionSignature(section, settings)
        val now = System.currentTimeMillis()
        memorySectionPage(section, signature, now)?.let { return it }
        return sectionGate(section).withLock {
            memorySectionPage(section, signature, now)?.let { return@withLock it }
            withContext(Dispatchers.IO) {
                val meta = menuSectionCache.readMeta(section.key)
                    ?: return@withContext NewFilmsPage(null, true)
                val listed = menuSectionCache.readParsed(section.key, meta.fetchedAtMs)
                    ?.let { NewFilmsList.decode(0, meta.fetchedAtMs, it) }
                if (listed != null && listed.tiles.isNotEmpty()) {
                    sectionsByKey[section.key] = signature to listed
                    val age = now - meta.fetchedAtMs
                    diagnostic { Log.i(TAG, "menu section list hit key=${section.key} ageMs=$age tiles=${listed.tiles.size}") }
                    return@withContext NewFilmsPage(
                        listed,
                        NewFilmsFreshness.needsNetwork(meta.fetchedAtMs, now),
                    )
                }
                val snapshot = menuSectionCache.read(section.key)
                    ?: return@withContext NewFilmsPage(null, true)
                val ready = filmsFromListing(snapshot.html, 0, settings, snapshot.fetchedAtMs)
                if (ready !is NewFilmsResult.Ready || ready.tiles.isEmpty()) {
                    return@withContext NewFilmsPage(null, true)
                }
                rememberSection(section, signature, ready)
                val age = now - snapshot.fetchedAtMs
                diagnostic { Log.i(TAG, "menu section disk hit key=${section.key} ageMs=$age tiles=${ready.tiles.size}") }
                NewFilmsPage(ready, NewFilmsFreshness.needsNetwork(snapshot.fetchedAtMs, now))
            }
        }
    }

    suspend fun refreshMenuSection(section: MenuSectionForum.Section): NewFilmsResult {
        val settings = settingsRepository.settings.first()
        val started = System.currentTimeMillis()
        val result = withContext(Dispatchers.IO) {
            try {
                TvSearchFaultStore.maybeThrow(appContext)
                val baseClient = OkHttpClient.Builder()
                    .connectTimeout(20, TimeUnit.SECONDS)
                    .readTimeout(25, TimeUnit.SECONDS)
                    .build()
                val httpClient = OfficialRuTrackerProxy.maybeWrapClient(
                    baseClient,
                    officialProxyEnabled = settings.officialProxyEnabled,
                    systemVpnActive = OfficialRuTrackerProxy.systemVpnActive(appContext),
                    appContext = appContext,
                )
                val client = buildRuTrackerClient(httpClient)
                val listing = fetchForumHtml(client, MenuSectionForum.listingPath(section))
                    ?: return@withContext NewFilmsResult.Failed("RUTRACKER_UNAVAILABLE")
                val parsed = filmsFromListing(listing, 0, settings, System.currentTimeMillis())
                if (parsed is NewFilmsResult.Ready && parsed.tiles.isNotEmpty()) {
                    menuSectionCache.write(
                        section.key,
                        MenuSectionForum.forumFilterParam(section),
                        listing,
                        parsed.fetchedAtMs,
                    )
                    rememberSection(section, sectionSignature(section, settings), parsed)
                }
                parsed
            } catch (http: RuTrackerHttpException) {
                NewFilmsResult.Failed("HTTP_${http.httpStatus}")
            } catch (_: java.io.IOException) {
                NewFilmsResult.Failed("RUTRACKER_UNAVAILABLE")
            } catch (_: Throwable) {
                NewFilmsResult.Failed("RUTRACKER_UNAVAILABLE")
            }
        }
        val tiles = (result as? NewFilmsResult.Ready)?.tiles?.size ?: -1
        diagnostic { Log.i(TAG, "menu section network key=${section.key} tiles=$tiles ms=${System.currentTimeMillis() - started}") }
        return result
    }

    private fun menuYearResult(result: NewFilmsResult, year: Int, singleYear: Boolean): NewFilmsResult {
        val ready = result as? NewFilmsResult.Ready ?: return result
        if (singleYear) return ready
        return ready.copy(tiles = ready.tiles.filter { tile -> tile.year == null || tile.year == year })
    }

    private suspend fun filmsFromListing(
        listing: String,
        year: Int,
        settings: AppSettings,
        fetchedAtMs: Long,
    ): NewFilmsResult {
        val page = RuTrackerHtmlParser.parseSearchPage(listing)
        if (page.rows.isEmpty()) {
            return when (classifyEmptySearchHtml(listing)) {
                EmptySearchHtml.Auth -> {
                    _authPrompts.tryEmit(TvAuthPrompt.SignIn)
                    NewFilmsResult.Failed("RUTRACKER_AUTH_REQUIRED")
                }
                EmptySearchHtml.Clearance -> {
                    cfClearanceStore.clear()
                    _authPrompts.tryEmit(TvAuthPrompt.CloudflareClearance)
                    NewFilmsResult.Failed("RUTRACKER_CLOUDFLARE")
                }
                EmptySearchHtml.NothingFound -> NewFilmsResult.Ready(
                    year,
                    emptyList(),
                    0,
                    fetchedAtMs,
                )
                EmptySearchHtml.Unavailable -> NewFilmsResult.Failed("RUTRACKER_UNAVAILABLE")
            }
        }
        val mutable = page.rows.map { row ->
            val url = buildTopicUrl(row.topicId)
            val titleRaw = if (row.tags.isNotBlank()) "${row.title} ${row.tags}" else row.title
            val item = SearchResultItem(
                url = url,
                titleRaw = titleRaw,
                forumId = row.forumId.toIntOrNull(),
                sizeBytes = row.sizeBytes,
                seeders = row.seeds ?: 0,
                leechers = row.leeches ?: 0,
                qualityTags = emptyList(),
            )
            val parsed = SearchParseAlgo.parseRow(titleRaw, url)
            SearchFilterPipeline.MutableRelease(item, record = null).apply {
                filmKey = parsed.filmKey
                parseTitles = parsed.titles
                parseYear = parsed.year
                parseQualityTags = parsed.qualityTags
            }
        }
        applyStoredKnowledge(mutable)
        codecStore.getOrProbe()
        val filtered = SearchFilterPipeline.applyPipeline(
            mutable,
            settings.audioLanguageCodes,
            settings.minSeeders,
            codecStore,
            settings.releaseQuality,
        )
        return NewFilmsResult.Ready(
            year,
            filtered.tiles,
            filtered.hiddenLargeReleases,
            fetchedAtMs,
        )
    }

    private fun gate(year: Int): Mutex = yearGate.getOrPut(year) { Mutex() }

    private fun memoryPage(year: Int, signature: String, now: Long): NewFilmsPage? {
        val stored = filmsByYear[year] ?: return null
        if (stored.first != signature) return null
        val ready = stored.second
        val age = now - ready.fetchedAtMs
        diagnostic { Log.i(TAG, "new films memory hit year=$year ageMs=$age tiles=${ready.tiles.size}") }
        return NewFilmsPage(ready, NewFilmsFreshness.needsNetwork(ready.fetchedAtMs, now))
    }

    private fun rememberFilms(year: Int, signature: String, ready: NewFilmsResult.Ready) {
        filmsByYear[year] = signature to ready
        runCatching {
            newFilmsCache.writeParsed(year, ready.fetchedAtMs, NewFilmsList.encode(ready))
        }
    }

    private fun filmsSignature(year: Int, settings: AppSettings): String {
        val languages = settings.audioLanguageCodes.sorted().joinToString(",")
        return "$year|${settings.releaseQuality.name}|${settings.minSeeders}|$languages"
    }

    private fun sectionGate(section: MenuSectionForum.Section): Mutex =
        sectionGates.getOrPut(section.key) { Mutex() }

    private fun memorySectionPage(
        section: MenuSectionForum.Section,
        signature: String,
        now: Long,
    ): NewFilmsPage? {
        val stored = sectionsByKey[section.key] ?: return null
        if (stored.first != signature) return null
        val ready = stored.second
        val age = now - ready.fetchedAtMs
        diagnostic { Log.i(TAG, "menu section memory hit key=${section.key} ageMs=$age tiles=${ready.tiles.size}") }
        return NewFilmsPage(ready, NewFilmsFreshness.needsNetwork(ready.fetchedAtMs, now))
    }

    private fun rememberSection(
        section: MenuSectionForum.Section,
        signature: String,
        ready: NewFilmsResult.Ready,
    ) {
        sectionsByKey[section.key] = signature to ready
        runCatching {
            menuSectionCache.writeParsed(section.key, ready.fetchedAtMs, NewFilmsList.encode(ready))
        }
    }

    private fun sectionSignature(section: MenuSectionForum.Section, settings: AppSettings): String {
        val languages = settings.audioLanguageCodes.sorted().joinToString(",")
        return "${section.key}|${settings.releaseQuality.name}|${settings.minSeeders}|$languages"
    }

    private suspend fun fetchForumHtml(client: RuTrackerHttpClient, path: String): String? {
        val result = RuTrackerDirectFetch(client).fetchPath(path)
        return when (result) {
            is RuTrackerDirectFetchResult.Ok -> result.html
            is RuTrackerDirectFetchResult.NeedSignIn -> {
                _authPrompts.tryEmit(TvAuthPrompt.SignIn)
                null
            }
            is RuTrackerDirectFetchResult.NeedClearance -> {
                cfClearanceStore.clear()
                _authPrompts.tryEmit(TvAuthPrompt.CloudflareClearance)
                null
            }
            is RuTrackerDirectFetchResult.HttpError ->
                throw RuTrackerHttpException(result.status, result.body)
        }
    }

    companion object {
        private const val TAG = "SearchRepository"

        fun pickTileForFilm(tiles: List<SearchTile>, cleanTitle: String, year: Int?): SearchTile? {
            val titleFold = cleanTitle.trim().lowercase()
            val normKey = year?.let { FilmGrouping.normalizeGroupKey(cleanTitle.trim(), it) }

            if (normKey != null) {
                tiles.firstOrNull { it.id == normKey }?.let { return it }
                tiles.firstOrNull { tile ->
                    tile.members.any { m ->
                        FilmGrouping.isGroupedFilmKey(m.filmKey) && m.filmKey == normKey
                    }
                }?.let { return it }
                tiles.firstOrNull { tile ->
                    tile.members.any { m ->
                        FilmGrouping.isGroupedFilmKey(m.filmKey) &&
                            m.filmKey?.endsWith("|$year") == true &&
                            m.filmKey!!.removeSuffix("|$year").let { fk ->
                                FilmGrouping.normalizeTitleKey(cleanTitle.trim()) == fk ||
                                    fk.contains(FilmGrouping.normalizeTitleKey(cleanTitle.trim()))
                            }
                    }
                }?.let { return it }
            }

            if (year != null) {
                val target = FilmGroupKey(cleanTitle.trim(), year)
                tiles.firstOrNull { tile ->
                    tile.members.any { m ->
                        val r = m.record ?: return@any false
                        val ct = r.cleanTitle?.trim() ?: return@any false
                        val y = r.year ?: return@any false
                        FilmGroupKey(ct, y) == target
                    }
                }?.let { return it }
            }
            return tiles.firstOrNull { tile ->
                tile.members.any { m ->
                    m.record?.cleanTitle?.trim()?.lowercase() == titleFold
                }
            } ?: tiles.firstOrNull {
                it.displayTitle.trim().lowercase() == titleFold
            } ?: tiles.firstOrNull {
                it.displayTitle.trim().lowercase().contains(titleFold)
            }
        }
    }
}
