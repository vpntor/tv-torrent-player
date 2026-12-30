package org.tvtorrentplayer.tv.ui.details

import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.CancellationException
import org.tvtorrentplayer.tv.download.TransferStart
import org.tvtorrentplayer.tv.download.TransferWork
import org.tvtorrentplayer.tv.download.transferMetadata
import org.tvtorrentplayer.tv.MainActivity
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.data.bookmarks.BookmarkIds
import org.tvtorrentplayer.tv.data.continuewatching.ContinueWatchingEntry
import org.tvtorrentplayer.tv.data.continuewatching.ContinueWatchingRepository
import org.tvtorrentplayer.tv.codec.CodecCapabilitiesStore
import org.tvtorrentplayer.tv.poster.TopicExcerpt
import org.tvtorrentplayer.tv.ui.PosterBinding
import org.tvtorrentplayer.tv.ui.PosterMarkView
import org.tvtorrentplayer.tv.download.DownloadId
import org.tvtorrentplayer.tv.download.DownloadScopeKind
import org.tvtorrentplayer.tv.download.DownloadScopeMap
import org.tvtorrentplayer.tv.download.ReleaseTransfers
import org.tvtorrentplayer.tv.download.TransferFailure
import org.tvtorrentplayer.tv.playback.tracks.ReleaseListCodecSplit
import org.tvtorrentplayer.tv.search.ReleaseMember
import org.tvtorrentplayer.tv.search.SeriesEpisode
import org.tvtorrentplayer.tv.search.SeriesSeason
import org.tvtorrentplayer.tv.series.EpisodeRowProgress
import org.tvtorrentplayer.tv.series.SeriesCatalog
import org.tvtorrentplayer.tv.series.WatchPoint
import org.tvtorrentplayer.tv.trailer.TmdbTrailerClient
import org.tvtorrentplayer.tv.trailer.TmdbTrailerHttp
import org.tvtorrentplayer.tv.trailer.TrailerOpener
import org.tvtorrentplayer.tv.trailer.TrailerQuery
import java.util.Locale

class ReleaseDetailsFragment : Fragment() {

    private var members: List<ReleaseMember> = emptyList()
    private var selectedIndex: Int = 0
    private var posterUrl: String? = null
    private var filmDisplayTitle: String? = null
    private var filmYear: Int? = null
    private var fromHistory = false
    private var download: DownloadId? = null
    private var downloadUrl: String? = null
    private val selectedDownload get() = download?.takeIf { members.getOrNull(selectedIndex)?.url == downloadUrl }
    private var manualRelease = false
    private var selectedVideoProblem: String? = null

    private lateinit var codecStore: CodecCapabilitiesStore
    private var advertisedDecoders: Set<String> = emptySet()
    private var excerptJob: Job? = null
    private var detailsHeading: String = ""
    private var seriesGeneration: Int = 0
    private var audioGeneration: Int = 0
    private var seriesReady: Boolean = false
    private var seriesPage: SeriesPage? = null
    private var filmProgressGeneration: Int = 0
    private var restartArmed: Boolean = false
    private var episodeWaitLayout: ViewTreeObserver.OnGlobalLayoutListener? = null
    private var transferPanel: DetailsTransferPanel? = null
    private var metadata: Deferred<SeriesPage?>? = null
    private val transfers by lazy { ReleaseTransfers(TvApplication.from(requireContext())) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val raw = arguments?.getString(ARG_MEMBERS_JSON).orEmpty()
        if (raw.isNotBlank()) {
            members = json.decodeFromString(ListSerializer(ReleaseMember.serializer()), raw)
        }
        selectedIndex = arguments?.getInt(ARG_SELECTED_INDEX, 0) ?: 0
        fromHistory = arguments?.getBoolean(ARG_FROM_HISTORY) == true
        arguments?.getString(ARG_DOWNLOAD_HASH)?.let {
            download = DownloadId(it, arguments?.getString(ARG_DOWNLOAD_NODE))
            downloadUrl = members.getOrNull(selectedIndex)?.url
        }
        posterUrl = arguments?.getString(ARG_POSTER_URL)
        filmDisplayTitle = arguments?.getString(ARG_DISPLAY_TITLE)?.takeIf { it.isNotBlank() }
        val yearArg = arguments?.getInt(ARG_YEAR, Int.MIN_VALUE) ?: Int.MIN_VALUE
        filmYear = yearArg.takeIf { it != Int.MIN_VALUE }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = inflater.inflate(R.layout.fragment_release_details, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        codecStore = TvApplication.from(requireContext()).codecCapabilitiesStore
        if (members.isEmpty()) {
            requireActivity().onBackPressedDispatcher.onBackPressed()
            return
        }
        advertisedDecoders = codecStore.getOrProbeBlocking().mimeTypes
        selectCompatibleRelease()
        val releaseUrl = members[selectedIndex].url
        if (releaseUrl.isNotBlank()) {
            TvApplication.from(requireContext()).playbackGate.onDetailsOpened(releaseUrl)
        }
        view.findViewById<ImageView>(R.id.details_poster).clipToOutline = true
        val selected = members[selectedIndex.coerceIn(0, members.lastIndex)]
        bindMember(view, selected)
        bindReleaseCount(view)
        loadPoster(view, selected)

        bindAlternates(view, selected)

        if (releaseUrl.isNotBlank()) {
            viewLifecycleOwner.lifecycleScope.launch {
                org.tvtorrentplayer.tv.parse.PageKnowledge.learn(
                    TvApplication.from(requireContext()),
                    releaseUrl,
                )
            }
        }
        bindBookmark(view)
        bindTrailer(view)
        bindDownload(view)
        viewLifecycleOwner.lifecycleScope.launch {
            alignPlaybackMember(view)
            if (!isAdded) return@launch
            loadSeries(view, members[selectedIndex.coerceIn(0, members.lastIndex)])
        }
        val play = view.findViewById<Button>(R.id.details_play)
        val restart = view.findViewById<View>(R.id.details_restart)
        play.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch {
                alignPlaybackMember(view)
                if (!isAdded) return@launch
                startFilmPlayback(audio = null, fromStart = false)
            }
        }
        play.setOnKeyListener { _, keyCode, event ->
            if (event.action != KeyEvent.ACTION_DOWN || keyCode != KeyEvent.KEYCODE_DPAD_RIGHT) {
                false
            } else if (restart.visibility != View.VISIBLE) {
                false
            } else {
                restartArmed = true
                restart.requestFocus()
                true
            }
        }
        restart.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch {
                alignPlaybackMember(view)
                if (!isAdded) return@launch
                startFilmPlayback(audio = null, fromStart = true)
            }
        }
        restart.setOnFocusChangeListener { _, hasFocus ->
            if (!DetailsRestartFocus.stealBackToPlay(hasFocus, restartArmed)) return@setOnFocusChangeListener
            restart.post {
                if (!DetailsRestartFocus.stealBackToPlay(restart.hasFocus(), restartArmed)) return@post
                restartArmed = false
                if (play.isShown) play.requestFocus()
            }
        }
        play.requestFocus()
    }

    private fun selectCompatibleRelease() {
        selectedIndex = selectedIndex.coerceIn(members.indices)
        if (members[selectedIndex].url != downloadUrl && codecStore.unsupportedVideo(members[selectedIndex]) != null) {
            selectedIndex = members.indexOfFirst(::isMemberPlayable).takeIf { it >= 0 } ?: selectedIndex
        }
        selectedVideoProblem = codecStore.unsupportedVideo(members[selectedIndex])
    }

    private fun bindAlternates(view: View, selected: ReleaseMember) {
        val altContainer = view.findViewById<LinearLayout>(R.id.details_alternates_container)
        altContainer.removeAllViews()
        val altLabel = view.findViewById<TextView>(R.id.details_alternates_label)
        if (members.size > 1) {
            altLabel.visibility = View.VISIBLE
            altLabel.text = ReleaseCountSize.line(
                ReleaseHeading.line(
                    getString(R.string.details_other_releases),
                    members.size,
                ),
                formatSize(selected).let { if (it == "—") "" else it },
            )
            altContainer.visibility = View.VISIBLE
            val split = ReleaseListCodecSplit.split(members, advertisedDecoders, codecStore::unsupportedVideo)
            addCanPlayHeading(
                altContainer,
                split.playable.size,
                split.playable.firstOrNull()?.let { ReleaseDetailsModel.facts(it).video }.orEmpty(),
            )
            addAlternateRows(view, altContainer, split.playable, markUnsupported = false)
            addUnsupportedHeading(altContainer, split.unsupported.size)
            addAlternateRows(view, altContainer, split.unsupported, markUnsupported = true)
            markChosenRows(altContainer)
        }
    }

    override fun onResume() {
        super.onResume()
        val page = view ?: return
        val current = members.getOrNull(selectedIndex) ?: return
        if (selectedVideoProblem != codecStore.unsupportedVideo(current)) {
            manualRelease = false
            selectCompatibleRelease()
            val selected = members[selectedIndex]
            bindMember(page, selected)
            bindReleaseCount(page)
            bindAlternates(page, selected)
            loadPoster(page, selected)
            loadSeries(page, selected)
            page.findViewById<Button>(R.id.details_play).requestFocus()
            return
        }
        if (!seriesReady) return
        val seasons = seriesPage?.seasons.orEmpty()
        if (seasons.isNotEmpty()) {
            refreshEpisodeProgress(page)
        } else if (page.findViewById<View>(R.id.details_play).visibility == View.VISIBLE) {
            bindFilmWatchProgress(page)
        }
    }

    override fun onDestroy() {
        val releaseUrl = members.getOrNull(selectedIndex)?.url
        val ctx = context
        if (!releaseUrl.isNullOrBlank() && ctx != null) {
            TvApplication.from(ctx).playbackGate.onDetailsClosed(releaseUrl)
        }
        super.onDestroy()
    }

    private fun bindBookmark(view: View) {
        val button = view.findViewById<Button>(R.id.details_bookmark)
        val app = TvApplication.from(requireContext())
        val id = BookmarkIds.of(members, filmDisplayTitle, filmYear)
        val title = filmDisplayTitle?.takeIf { it.isNotBlank() }
            ?: ReleaseDetailsModel.heading(
                members[selectedIndex.coerceIn(0, members.lastIndex)],
                null,
                filmYear,
            )
        viewLifecycleOwner.lifecycleScope.launch {
            app.bookmarkRepository.items.collect { saved ->
                button.text = BookmarkActionLabel.line(
                    getString(
                        if (saved.any { it.id == id }) R.string.details_bookmark_remove
                        else R.string.details_bookmark,
                    ),
                    title,
                )
                view.findViewById<TextView>(R.id.details_title).text = SavedSize.line(
                    SavedTitle.line(
                        detailsHeading,
                        getString(R.string.details_saved),
                        saved.any { it.id == id },
                    ),
                    formatSize(members[selectedIndex.coerceIn(0, members.lastIndex)])
                        .let { if (it == "—") "" else it },
                )
            }
        }
        button.setOnClickListener {
            if (app.bookmarkRepository.isSaved(id)) {
                app.bookmarkRepository.remove(id)
            } else {
                app.bookmarkRepository.save(
                    members,
                    title,
                    filmYear,
                    posterUrl,
                    selectedIndex,
                )
            }
        }
    }

    private fun loadPoster(root: View, member: ReleaseMember) {
        val poster = root.findViewById<ImageView>(R.id.details_poster)
        val mark = root.findViewById<TextView>(R.id.details_poster_mark)
        val app = TvApplication.from(requireContext())
        val heading = ReleaseDetailsModel.heading(member, filmDisplayTitle, filmYear)
        val group = members
        PosterBinding.bind(poster, mark, heading, member.url, posterUrl ?: member.record?.posterUrl, details = true) {
            group.map { it.url }
        }
        val plot = root.findViewById<TextView>(R.id.details_plot)
        plot.visibility = View.GONE
        plot.text = ""
        showRuntime(root, null)
        excerptJob?.cancel()
        excerptJob = viewLifecycleOwner.lifecycleScope.launch {
            val excerpt = app.topicPosters.excerptForRelease(member.url)
            if (!isAdded) return@launch
            showPlot(plot, excerpt)
            showRuntime(root, excerpt)
        }
    }

    override fun onDestroyView() {
        excerptJob?.cancel()
        excerptJob = null
        transferPanel = null
        metadata = null
        seriesPage = null
        seriesReady = false
        view?.findViewById<ImageView>(R.id.details_poster)?.let(PosterBinding::clear)
        super.onDestroyView()
    }

    private fun showRuntime(root: View, excerpt: TopicExcerpt?) {
        showFact(root.findViewById(R.id.details_runtime), excerpt?.runtime.orEmpty()) {
            getString(R.string.details_runtime_label, it)
        }
    }

    private fun showPlot(plot: TextView, excerpt: TopicExcerpt?) {
        val text = excerpt?.description?.takeIf { it.isNotBlank() }
        if (text == null) {
            plot.visibility = View.GONE
            plot.text = ""
            return
        }
        plot.visibility = View.VISIBLE
        plot.text = text
    }

    private fun bindMember(root: View, member: ReleaseMember) {
        val heading = ReleaseDetailsModel.heading(member, filmDisplayTitle, filmYear)
        detailsHeading = heading
        val filmSaved = TvApplication.from(requireContext()).bookmarkRepository.isSaved(
            BookmarkIds.of(members, filmDisplayTitle, filmYear),
        )
        root.findViewById<TextView>(R.id.details_title).text = SavedSize.line(
            SavedTitle.line(
                heading,
                getString(R.string.details_saved),
                filmSaved,
            ),
            formatSize(member).let { if (it == "—") "" else it },
        )
        val poster = root.findViewById<ImageView>(R.id.details_poster)
        if (poster.drawable == null) {
            PosterMarkView.showLetter(
                poster,
                root.findViewById(R.id.details_poster_mark),
                heading,
            )
        }
        showFact(root.findViewById(R.id.details_size), formatSize(member)) {
            getString(R.string.details_size_label, it)
        }
        val facts = ReleaseDetailsModel.facts(member)
        showFact(root.findViewById(R.id.details_quality), facts.quality) {
            getString(R.string.details_quality_label, it)
        }
        showFact(root.findViewById(R.id.details_codec), facts.video) {
            getString(R.string.details_codec_label, it)
        }
        showFact(root.findViewById(R.id.details_audio), facts.audio) {
            getString(R.string.details_audio_label, it)
        }
        root.findViewById<TextView>(R.id.details_seeders).text = getString(
            R.string.search_seeders_leechers,
            member.seeders,
            member.leechers,
        )
        val playDetail = ReleaseDetailsModel.playButtonDetail(member)
        val playText =
            if (playDetail.isBlank()) getString(R.string.details_play)
            else getString(R.string.details_play_named, playDetail)
        root.findViewById<Button>(R.id.details_play).text =
            if (isMemberUnsupportedCodec(member)) {
                PlayButtonLabel.label(
                    playText,
                    missingCodecs(member),
                )
            } else {
                playText
            }
        showSeriesChip(root, member.titleRaw)
        val warn = root.findViewById<TextView>(R.id.details_codec_warning)
        if (isMemberUnsupportedCodec(member)) {
            warn.visibility = View.VISIBLE
            warn.text = SelectedReleaseWarning.text(
                missingCodecs(member),
                getString(R.string.details_format_unsupported),
            )
        } else {
            warn.visibility = View.GONE
        }
    }

    private fun addCanPlayHeading(container: LinearLayout, count: Int, codec: String) {
        val line = CanPlayHeading.line(getString(R.string.details_can_play), count) ?: return
        val heading = TextView(requireContext()).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                val density = resources.displayMetrics.density
                topMargin = (16 * density).toInt()
                bottomMargin = (8 * density).toInt()
            }
            text = CanPlayCodec.line(line, codec)
            setTextColor(requireContext().getColor(R.color.tv_text_primary))
            textSize = 22f
            isFocusable = false
            isFocusableInTouchMode = false
        }
        container.addView(heading)
    }

    private fun addUnsupportedHeading(container: LinearLayout, count: Int) {
        val line = UnsupportedHeading.line(getString(R.string.details_cannot_play), count) ?: return
        val heading = TextView(requireContext()).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                val density = resources.displayMetrics.density
                topMargin = (16 * density).toInt()
                bottomMargin = (8 * density).toInt()
            }
            text = line
            setTextColor(requireContext().getColor(R.color.tv_text_primary))
            textSize = 22f
            isFocusable = false
            isFocusableInTouchMode = false
        }
        container.addView(heading)
    }

    private fun addAlternateRows(
        root: View,
        container: LinearLayout,
        rows: List<ReleaseMember>,
        markUnsupported: Boolean,
    ) {
        val label = getString(R.string.details_format_unsupported)
        for (member in rows) {
            val index = members.indexOfFirst { it === member }
            if (index < 0) continue
            val row = layoutInflater.inflate(R.layout.item_release_row, container, false)
            row.findViewById<TextView>(R.id.release_row_title).text =
                ReleaseRowSize.line(
                    ReleaseDetailsModel.releaseDistinction(member),
                    formatSize(member).let { if (it == "—") "" else it },
                )
            row.findViewById<TextView>(R.id.release_row_meta).text =
                getString(R.string.search_seeders_leechers, member.seeders, member.leechers) +
                    " · ${formatSize(member)}"
            val unsupported = row.findViewById<TextView>(R.id.release_row_unsupported)
            if (markUnsupported) {
                unsupported.visibility = View.VISIBLE
                unsupported.text = MissingCodecLabel.line(
                    missingCodecs(member),
                ) ?: label
            } else {
                unsupported.visibility = View.GONE
            }
            row.tag = index
            row.setOnClickListener {
                manualRelease = true
                selectedIndex = index
                selectedVideoProblem = codecStore.unsupportedVideo(member)
                bindMember(root, member)
                markChosenRows(container)
                loadPoster(root, member)
                loadSeries(root, member)
            }
            container.addView(row)
        }
    }

    private fun showSeriesChip(root: View, titleRaw: String) {
        val row = root.findViewById<View>(R.id.details_chip_row)
        val chip = ReleaseDetailsModel.seriesChip(titleRaw)
        if (chip == null) {
            row.visibility = View.GONE
            return
        }
        row.visibility = View.VISIBLE
        root.findViewById<TextView>(R.id.details_series_chip).text = chip
    }

    private fun showFact(view: TextView, value: String, label: (String) -> String) {
        if (value.isBlank() || value == "—") {
            view.visibility = View.GONE
            return
        }
        view.visibility = View.VISIBLE
        view.text = label(value)
    }

    private fun bindReleaseCount(root: View) {
        val countView = root.findViewById<TextView>(R.id.details_release_count)
        val count = ReleaseDetailsModel.releaseCountToShow(members.size)
        if (count == null) {
            countView.visibility = View.GONE
            return
        }
        countView.visibility = View.VISIBLE
        val playsThis = getString(R.string.details_plays_this)
        val playable = members.count { !isMemberUnsupportedCodec(it) }
        countView.text = PlayableHeading.line(playsThis, playable)
            ?: resources.getQuantityString(R.plurals.release_count, count, count)
    }

    private fun markChosenRows(container: LinearLayout) {
        val playsThis = getString(R.string.details_plays_this)
        for (i in 0 until container.childCount) {
            val row = container.getChildAt(i)
            val index = (row.tag as? Number)?.toInt() ?: continue
            val chosen = row.findViewById<TextView>(R.id.release_row_chosen)
            if (ReleaseDetailsModel.marksChosenRelease(index, selectedIndex, members.size)) {
                chosen.visibility = View.VISIBLE
                val member = members.getOrNull(index)
                chosen.text = if (member != null && isMemberUnsupportedCodec(member)) {
                    ChosenReleaseLabel.label(
                        playsThis,
                        missingCodecs(member),
                    )
                } else {
                    val seedersText = if (member != null) "${member.seeders} seeders" else ""
                    val leechersText = if (member != null) "${member.leechers} leechers" else ""
                    PlaysThisLeechers.line(
                        PlaysThisSeeders.line(
                            PlaysThisCodec.line(
                                ChosenPlayableLabel.line(
                                    playsThis,
                                    if (member != null) formatSize(member) else "",
                                ),
                                if (member != null) ReleaseDetailsModel.facts(member).video else "",
                            ),
                            seedersText,
                        ),
                        leechersText,
                    )
                }
            } else {
                chosen.visibility = View.GONE
            }
        }
    }

    private fun bindDownload(view: View) {
        val app = TvApplication.from(requireContext())
        transferPanel = DetailsTransferPanel(view, app, transfers, viewLifecycleOwner)
        view.findViewById<Button>(R.id.details_download).setOnClickListener {
            startDownload(DownloadScopeKind.ALL, season = null, episodeFileIndex = null)
        }
        view.findViewById<Button>(R.id.details_delete).setOnClickListener {
            deleteDownload(DownloadScopeKind.ALL, season = null, episodeFileIndex = null)
        }
    }

    private fun loadSeries(view: View, member: ReleaseMember) {
        val generation = ++seriesGeneration
        seriesReady = false
        seriesPage = null
        val list = view.findViewById<LinearLayout>(R.id.details_episodes)
        list.visibility = View.GONE
        val expectsEpisodes = ReleaseDetailsModel.expectsEpisodeList(member.titleRaw)
        val app = TvApplication.from(requireContext())
        val controller = SeriesPageController(app)
        val savedDownload = selectedDownload
        val refresh = viewLifecycleOwner.lifecycleScope.async(Dispatchers.IO) {
            try {
                controller.load(member, savedDownload?.hash)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        metadata = refresh
        transferPanel?.select(member.url, expectsEpisodes, savedDownload)
        viewLifecycleOwner.lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) { controller.saved(member) }
                ?.takeIf { savedDownload == null || it.metadata.infoHash.equals(savedDownload.hash, true) }
            if (!isAdded || generation != seriesGeneration) return@launch
            val hasSavedList = saved != null && saved.seasons.isNotEmpty()
            when (EpisodeListPaint.onOpen(hasSavedList).surface) {
                EpisodeListPaint.Surface.List -> {
                    if (saved != null) {

                        showEpisodeRows(view, saved, ready = false, selectFileIndex = null, moveFocus = true)
                    }
                }
                EpisodeListPaint.Surface.Loading -> {
                    if (expectsEpisodes) showEpisodeLoading(view) else hideEpisodeLoading(view)

                    if (fromHistory && !expectsEpisodes) bindFilmWatchProgress(view)
                }
            }
            val page = refresh.await()
            if (!isAdded || generation != seriesGeneration) return@launch
            val failed = page == null
            if (failed) metadata = null
            val sameList = EpisodeListPaint.sameSeasons(saved?.seasons, page?.seasons)
            when (EpisodeListPaint.afterRefresh(hasSavedList, failed, sameList)) {
                EpisodeListPaint.Refresh.Keep -> {
                    if (page != null) {
                        seriesPage = page
                        seriesReady = true
                        transferPanel?.bind(page)
                        hideEpisodeLoading(view)
                        EpisodeListView.updateProgress(
                            list,
                            app.episodeProgress.points(page.metadata.infoHash),
                        )
                    }
                }
                EpisodeListPaint.Refresh.Replace -> {
                    if (page == null || page.seasons.isEmpty()) {
                        showNoEpisodeList(view, page, expectsEpisodes)
                    } else {
                        val hadRows = list.isShown && list.childCount > 0
                        val keep = EpisodeListPaint.keptFileIndex(
                            EpisodeListView.focusedFileIndex(list),
                            SeriesCatalog.episodesInOrder(page.seasons).map { it.fileIndex }.toSet(),
                        )
                        showEpisodeRows(
                            view,
                            page,
                            ready = true,
                            selectFileIndex = if (hadRows) keep else null,
                            moveFocus = !hadRows || keep != null,
                        )
                    }
                }
                EpisodeListPaint.Refresh.Failed -> showNoEpisodeList(view, null, expectsEpisodes)
            }
        }
    }

    private fun showEpisodeRows(
        view: View,
        page: SeriesPage,
        ready: Boolean,
        selectFileIndex: Int?,
        moveFocus: Boolean,
    ) {
        val list = view.findViewById<LinearLayout>(R.id.details_episodes)
        seriesReady = ready
        seriesPage = page
        hideEpisodeLoading(view)
        showSeriesActions(view)
        val progress = TvApplication.from(requireContext()).episodeProgress.points(page.metadata.infoHash)
        val focusFile = selectFileIndex ?: if (fromHistory && moveFocus && seriesGeneration == 1) {
            EpisodeListPaint.continueFileIndex(page.seasons, progress)
        } else null
        val focusTarget = EpisodeListView.show(
            container = list,
            seasons = page.seasons,
            seasonDownloads = SeriesCatalog.moreThanOneSeason(page.seasons),
            seasonLabel = { number -> getString(R.string.details_season_number, number) },
            extrasLabel = getString(R.string.details_extras),
            onPlay = { episode -> playEpisode(episode) },
            onDownloadEpisode = { episode ->
                startDownload(DownloadScopeKind.EPISODE, episode.season, episode.fileIndex)
            },
            onDeleteEpisode = { episode ->
                deleteDownload(DownloadScopeKind.EPISODE, episode.season, episode.fileIndex)
            },
            onDownloadSeason = { season ->
                startDownload(DownloadScopeKind.SEASON, season, null)
            },
            onRestart = { episode -> restartEpisode(episode) },
            progress = progress,
            selectFileIndex = focusFile,
        )
        transferPanel?.bind(page)
        wireDetailsFocus(view)
        bindAudioChoices(view, series = true)
        if (!moveFocus) {
            (activity as? MainActivity)?.revealTitleFocus(view)
            return
        }
        if (focusTarget == null || !focusTarget.requestFocus()) {
            (activity as? MainActivity)?.restoreTitleFocus(view)
        } else {
            (activity as? MainActivity)?.revealTitleFocus(view)
        }
    }

    private fun showNoEpisodeList(view: View, page: SeriesPage?, expectsEpisodes: Boolean) {
        val list = view.findViewById<LinearLayout>(R.id.details_episodes)
        seriesReady = true
        seriesPage = page
        if (expectsEpisodes && page == null) showEpisodeError(view) else hideEpisodeLoading(view)
        list.visibility = View.GONE
        showMovieActions(view)
        transferPanel?.bind(page)
        bindAudioChoices(view, series = false)
        (activity as? MainActivity)?.restoreTitleFocus(view)
    }

    private fun showEpisodeLoading(view: View) {
        val row = view.findViewById<View>(R.id.details_episodes_loading)
        val spinner = view.findViewById<View>(R.id.details_episodes_spinner)
        val status = view.findViewById<TextView>(R.id.details_episodes_status)
        row.visibility = View.VISIBLE
        spinner.visibility = View.VISIBLE
        status.setTextColor(requireContext().getColor(R.color.tv_text_primary))
        status.text = getString(R.string.details_episodes_loading)
        revealEpisodeWait(row)
    }

    private fun showEpisodeError(view: View) {
        val row = view.findViewById<View>(R.id.details_episodes_loading)
        val spinner = view.findViewById<View>(R.id.details_episodes_spinner)
        val status = view.findViewById<TextView>(R.id.details_episodes_status)
        row.visibility = View.VISIBLE
        spinner.visibility = View.GONE
        status.setTextColor(requireContext().getColor(R.color.tv_warning))
        status.text = getString(R.string.details_episodes_failed)
        revealEpisodeWait(row)
    }

    private fun revealEpisodeWait(row: View) {
        episodeWaitLayout?.let { row.viewTreeObserver.removeOnGlobalLayoutListener(it) }
        val listener = ViewTreeObserver.OnGlobalLayoutListener {
            if (!row.isShown || row.height == 0) return@OnGlobalLayoutListener
            val scroll = scrollParent(row) ?: return@OnGlobalLayoutListener
            val rowTop = topWithin(row, scroll)
            val target = (rowTop + row.height - scroll.height + 24).coerceAtLeast(0)
            if (scroll.scrollY != target) scroll.scrollTo(0, target)
        }
        episodeWaitLayout = listener
        row.viewTreeObserver.addOnGlobalLayoutListener(listener)
    }

    private fun scrollParent(row: View): ScrollView? {
        var parent = row.parent
        while (parent is View) {
            if (parent is ScrollView) return parent
            parent = parent.parent
        }
        return null
    }

    private fun topWithin(child: View, ancestor: View): Int {
        var y = 0
        var current = child
        while (current !== ancestor) {
            y += current.top
            val parent = current.parent
            if (parent !is View) break
            current = parent
        }
        return y
    }

    private fun hideEpisodeLoading(view: View) {
        val row = view.findViewById<View>(R.id.details_episodes_loading)
        episodeWaitLayout?.let { row.viewTreeObserver.removeOnGlobalLayoutListener(it) }
        episodeWaitLayout = null
        row.visibility = View.GONE
    }

    private fun showMovieActions(view: View) {
        val play = view.findViewById<Button>(R.id.details_play)
        play.visibility = View.VISIBLE
        bindFilmWatchProgress(view)
    }

    private fun showSeriesActions(view: View) {
        view.findViewById<Button>(R.id.details_play).visibility = View.GONE
        hideFilmWatch(view)
    }

    private fun playEpisode(episode: SeriesEpisode) {
        val app = TvApplication.from(requireContext())
        val member = members[selectedIndex.coerceIn(0, members.lastIndex)]
        val hash = seriesPage?.metadata?.infoHash
        val point = if (hash == null) null else app.episodeProgress.point(hash, episode.fileIndex)
        val resume = DetailsWatchUi.resumeMs(point?.positionMs, fromStart = false)
        app.playbackGate.playAt(
            member,
            episode.fileIndex,
            resume,
            DetailsWatchUi.ownResumeByte(point?.playbackByte, resume),
            knownMagnet = seriesPage?.magnet,
        )
    }

    private fun restartEpisode(episode: SeriesEpisode) {
        val app = TvApplication.from(requireContext())
        val member = members[selectedIndex.coerceIn(0, members.lastIndex)]
        val hash = seriesPage?.metadata?.infoHash
        if (!hash.isNullOrBlank()) app.episodeProgress.restart(hash, episode.fileIndex, member.url)
        app.playbackGate.playAt(
            member,
            episode.fileIndex,
            DetailsWatchUi.resumeMs(null, fromStart = true),
            0L,
            knownMagnet = seriesPage?.magnet,
        )
    }

    private fun refreshEpisodeProgress(view: View) {
        val hash = seriesPage?.metadata?.infoHash ?: return
        val list = view.findViewById<LinearLayout>(R.id.details_episodes)
        EpisodeListView.updateProgress(
            list,
            TvApplication.from(requireContext()).episodeProgress.points(hash),
        )
    }

    private fun bindFilmWatchProgress(view: View) {
        val generation = ++filmProgressGeneration
        val play = view.findViewById<View>(R.id.details_play)
        if (play.visibility != View.VISIBLE) {
            hideFilmWatch(view)
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val app = TvApplication.from(requireContext())
            val member = members.getOrNull(selectedIndex.coerceIn(0, members.lastIndex)) ?: return@launch
            val entry = withContext(Dispatchers.IO) {
                filmEntryFrom(app.continueWatchingRepository.listAll(), member)
            }
            if (!isAdded || generation != filmProgressGeneration) return@launch
            if (view.findViewById<View>(R.id.details_play).visibility != View.VISIBLE) {
                hideFilmWatch(view)
                return@launch
            }
            val point = entry?.let { saved ->
                WatchPoint(
                    positionMs = saved.position_ms,
                    durationMs = saved.duration_ms,
                    updatedAtMs = saved.last_watched_at,
                    playbackByte = saved.playback_byte,
                )
            }
            val ui = DetailsWatchUi.bar(point)
            val bar = view.findViewById<ProgressBar>(R.id.details_watch_progress)
            if (ui.barPermille <= 0) {
                bar.visibility = View.GONE
            } else {
                bar.visibility = View.VISIBLE
                bar.max = EpisodeRowProgress.BAR_MAX
                bar.progress = ui.barPermille
            }
            showFilmRestart(view, DetailsWatchUi.showRestart(point?.positionMs))
        }
    }

    private fun hideFilmWatch(view: View) {
        filmProgressGeneration++
        view.findViewById<View>(R.id.details_restart).visibility = View.GONE
        view.findViewById<View>(R.id.details_watch_progress).visibility = View.GONE
        restartArmed = false
        wireDetailsFocus(view)
    }

    private fun showFilmRestart(view: View, show: Boolean) {
        val play = view.findViewById<View>(R.id.details_play)
        val restart = view.findViewById<View>(R.id.details_restart)
        val visible = show && play.visibility == View.VISIBLE
        restart.visibility = if (visible) View.VISIBLE else View.GONE
        restart.isFocusable = visible
        restart.isFocusedByDefault = false
        if (!visible) restartArmed = false
        wireDetailsFocus(view)
        if (!visible) return
        restart.post {
            if (!DetailsRestartFocus.stealBackToPlay(restart.hasFocus(), restartArmed)) return@post
            restartArmed = false
            if (play.isShown) play.requestFocus()
        }
    }

    private suspend fun startFilmPlayback(audio: AudioOption?, fromStart: Boolean) {
        val app = TvApplication.from(requireContext())
        val member = members[selectedIndex.coerceIn(0, members.lastIndex)]

        val page = seriesPage?.takeIf { it.releaseUrl == member.url }
        val magnet = page?.magnet ?: selectedDownload?.let {

            withContext(Dispatchers.IO) { SeriesPageController(app).downloadMagnet(it.hash, member.url) }
        }
        val entries = withContext(Dispatchers.IO) { app.continueWatchingRepository.listAll() }
        val saved = filmEntryFrom(entries, member)
        if (fromStart) {
            withContext(Dispatchers.IO) {
                ContinueWatchingRepository.filmEntries(
                    entries,
                    members.map { it.url },
                    filmCleanTitle(),
                    filmYear ?: member.record?.year,
                    filmProgressTitle(member),
                    members.map { it.titleRaw },
                ).forEach { app.continueWatchingRepository.clearProgress(it.release_url) }
                val hash = page?.metadata?.infoHash
                if (!hash.isNullOrBlank()) app.episodeProgress.restartAll(hash, member.url)
            }
        }
        val resume = DetailsWatchUi.filmResumeMs(saved?.position_ms, saved?.duration_ms, fromStart)
        app.playbackGate.playAt(
            member = member,
            fileIndex = -1,
            resumeMs = resume,
            resumeByte = DetailsWatchUi.resumeByte(
                saved?.release_url,
                member.url,
                saved?.playback_byte,
                resume,
            ),
            audioLanguage = audio?.language,
            audioKind = audio?.kind,
            knownMagnet = magnet,
            history = saved?.takeIf { fromHistory && it.release_url == member.url },
        )
    }

    private fun filmCleanTitle(): String? =
        members.getOrNull(selectedIndex)?.record?.cleanTitle?.takeIf { it.isNotBlank() }

    private fun filmProgressTitle(member: ReleaseMember): String =
        filmDisplayTitle?.takeIf { it.isNotBlank() }
            ?: member.record?.cleanTitle?.takeIf { it.isNotBlank() }
            ?: ReleaseDetailsModel.heading(member, filmDisplayTitle, filmYear)

    private fun filmEntryFrom(
        entries: List<ContinueWatchingEntry>,
        member: ReleaseMember,
    ): ContinueWatchingEntry? = ContinueWatchingRepository.forFilm(
        entries,
        members.map { it.url },
        filmCleanTitle(),
        filmYear ?: member.record?.year,
        filmProgressTitle(member),
        members.map { it.titleRaw },
    )

    private fun startDownload(
        kind: DownloadScopeKind,
        season: Int?,
        episodeFileIndex: Int?,
    ) {
        val app = TvApplication.from(requireContext())
        val chosenIndex = selectedIndex.coerceIn(members.indices)
        val member = members[chosenIndex]
        val savedHash = selectedDownload?.hash
        val cached = seriesPage?.takeIf { it.releaseUrl == member.url }
        val refresh = metadata
        val requested = when (kind) {
            DownloadScopeKind.ALL -> null
            DownloadScopeKind.EPISODE -> setOfNotNull(episodeFileIndex)
            DownloadScopeKind.SEASON -> episodeFiles(cached?.seasons.orEmpty())
                .filter { it.season == season }.mapTo(linkedSetOf()) { it.fileIndex }
        }
        val work = TransferWork(member.url, requested, deleting = false)
        val title = filmDisplayTitle?.takeIf { it.isNotBlank() } ?: ReleaseDetailsModel.heading(member, null, filmYear)
        val group = members
        val year = filmYear
        val poster = posterUrl
        val service = transfers
        transferPanel?.submit(work) {
            val page = cached?.takeIf { it.metadata.files.isNotEmpty() } ?: transferMetadata(refresh) {
                withContext(Dispatchers.IO) { SeriesPageController(app).load(member, savedHash) }
            }

            if (page == null || page.releaseUrl != member.url ||
                (requested != null && page.metadata.infoHash != cached?.metadata?.infoHash)) {
                return@submit TransferStart(TransferFailure.FAILED)
            }
            val resumeByte = when {
                kind == DownloadScopeKind.EPISODE && episodeFileIndex != null -> {
                    val point = app.episodeProgress.point(page.metadata.infoHash, episodeFileIndex)
                    DetailsWatchUi.ownResumeByte(point?.playbackByte, point?.positionMs ?: 0L)
                }
                kind == DownloadScopeKind.ALL -> {
                    val saved = app.continueWatchingRepository.get(member.url)
                    DetailsWatchUi.resumeByte(saved?.release_url, member.url, saved?.playback_byte, saved?.position_ms ?: 0L)
                }
                else -> 0L
            }
            val started = service.download(
                magnet = page.magnet,
                infoHash = page.metadata.infoHash,
                title = title,
                torrentBytes = page.metadata.torrentBytes,
                files = page.metadata.files,
                episodeFiles = episodeFiles(page.seasons),
                kind = kind,
                season = season,
                episodeFileIndex = episodeFileIndex,
                resumeByte = resumeByte,
                preferredFileIndex = requested?.firstOrNull() ?: -1,
                releaseUrl = member.url,
            )
            if (started.failure == null) withContext(Dispatchers.IO) {
                service.bookmark(group, title, year, poster, chosenIndex)
            }
            started
        }
    }

    private fun deleteDownload(
        kind: DownloadScopeKind,
        season: Int?,
        episodeFileIndex: Int?,
    ) {
        val panel = transferPanel ?: return
        val url = members.getOrNull(selectedIndex)?.url ?: return
        val page = seriesPage?.takeIf { it.releaseUrl == url }
        val hash = panel.hash ?: return
        val pinned = selectedDownload
        val work = TransferWork(url, episodeFileIndex?.let { setOf(it) }, deleting = true, download = pinned)
        val service = transfers
        panel.submit(work) {
            TransferStart(service.delete(
                infoHash = hash,
                pinned = pinned,
                files = page?.metadata?.files.orEmpty(),
                episodeFiles = episodeFiles(page?.seasons.orEmpty()),
                kind = kind,
                season = season,
                episodeFileIndex = episodeFileIndex,
            ))
        }
    }

    private fun episodeFiles(seasons: List<SeriesSeason>): List<DownloadScopeMap.FileInRelease> =
        SeriesCatalog.episodesInOrder(seasons).map { episode ->
            DownloadScopeMap.FileInRelease(episode.fileIndex, episode.season)
        }

    private fun bindTrailer(view: View) {
        val button = view.findViewById<Button>(R.id.details_trailer)
        val status = view.findViewById<TextView>(R.id.details_trailer_status)
        button.visibility = View.GONE
        status.visibility = View.GONE
        val app = TvApplication.from(requireContext())
        val member = members.firstOrNull() ?: return
        val filmKey = members.firstNotNullOfOrNull { it.filmKey?.takeIf(String::isNotBlank) }
        val title = filmDisplayTitle ?: ReleaseDetailsModel.fromRaw(member.titleRaw, member.url).title
        val year = filmYear ?: member.record?.year
        val target = TrailerQuery.target(filmKey, title, year) ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val settings = app.settingsRepository.settings.first()
            if (settings.tmdbApiKey.isBlank()) return@launch
            val trailerLanguage = settings.audioLanguageCodes.firstOrNull { it.isNotBlank() }
                ?: settings.uiLanguageTag
            val cacheKey = app.trailerCache.key(target, trailerLanguage)
            val cached = app.trailerCache.read(cacheKey)
            val youtube = if (cached != null) {
                cached
            } else {
                val found = withContext(Dispatchers.IO) {
                    TmdbTrailerClient(TmdbTrailerHttp::fetch)
                        .youtubeKey(settings.tmdbApiKey, target, trailerLanguage)
                }
                app.trailerCache.save(cacheKey, found)
                found.orEmpty()
            }
            if (!isAdded) return@launch
            if (youtube.isBlank()) {
                status.visibility = View.VISIBLE
                status.text = getString(R.string.details_trailer_missing)
            } else {
                button.visibility = View.VISIBLE
                button.setOnClickListener { TrailerOpener.open(requireContext(), youtube) }
            }
            wireDetailsFocus(view)
        }
    }

    private suspend fun alignPlaybackMember(view: View) {

        if (fromHistory || manualRelease || download != null) return
        val app = TvApplication.from(requireContext())
        val settings = app.settingsRepository.settings.first()
        val expectsSeries = ReleaseDetailsModel.expectsEpisodeList(
            members.getOrNull(selectedIndex)?.titleRaw.orEmpty(),
        )
        val stored = if (expectsSeries) app.titleAudioMemory.load(audioKeys()) else null
        val language = stored?.language?.takeIf { it.isNotBlank() }
            ?: settings.audioLanguageCodes.firstOrNull { it.isNotBlank() }.orEmpty()
        val index = TitleAudioOptions.memberIndex(
            members,
            language,
            selectedIndex,
            ::isMemberPlayable,
        )
        if (manualRelease || index == selectedIndex) return
        selectedIndex = index
        val member = members[index]
        bindMember(view, member)
        if (seriesPage?.releaseUrl != member.url && seriesGeneration > 0) loadSeries(view, member)
        val container = view.findViewById<LinearLayout>(R.id.details_alternates_container)
        if (container.visibility == View.VISIBLE) markChosenRows(container)
    }

    private fun bindAudioChoices(view: View, series: Boolean, restoreOptionId: String? = null) {
        val generation = ++audioGeneration
        val list = view.findViewById<LinearLayout>(R.id.details_audio_choices)
        val label = view.findViewById<TextView>(R.id.details_audio_choices_label)
        val member = members.getOrNull(selectedIndex.coerceIn(0, members.lastIndex))
        val options = if (member == null) emptyList() else AudioChoiceRows.available(member)
        if (options.size < 2) {
            list.removeAllViews()
            list.visibility = View.GONE
            label.visibility = View.GONE
            wireDetailsFocus(view)
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            if (!isAdded || generation != audioGeneration) return@launch
            val app = TvApplication.from(requireContext())
            val settings = app.settingsRepository.settings.first()
            if (!isAdded || generation != audioGeneration) return@launch
            val stored = if (series) app.titleAudioMemory.load(audioKeys()) else null
            val target = settings.audioLanguageCodes.firstOrNull { it.isNotBlank() }.orEmpty()
            val rows = AudioChoiceRows.present(
                options,
                series,
                stored,
                target,
                ::audioOptionLabel,
                getString(R.string.details_play),
            )
            if (rows.size < 2) {
                list.removeAllViews()
                list.visibility = View.GONE
                label.visibility = View.GONE
                wireDetailsFocus(view)
                return@launch
            }
            list.removeAllViews()
            label.visibility = View.VISIBLE
            label.text = getString(
                if (series) R.string.details_audio_on_series else R.string.details_audio_on_film,
            )
            list.visibility = View.VISIBLE
            val density = resources.displayMetrics.density
            for (row in rows) {
                val button = layoutInflater.inflate(R.layout.item_audio_row, list, false) as Button
                button.id = View.generateViewId()
                button.tag = row.option.id()
                button.text = row.text
                button.contentDescription = row.text
                button.isFocusable = true
                button.isFocusableInTouchMode = true
                button.isClickable = true
                if (row.startsPlayback) {
                    button.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_play, 0, 0, 0)
                    button.compoundDrawablePadding = (12 * density).toInt()
                    button.setBackgroundResource(R.drawable.bg_button_secondary)
                    button.setTextColor(requireContext().getColor(R.color.tv_text_primary))
                    button.setOnClickListener { onFilmAudioPlay(view, row.option) }
                } else {
                    button.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0)
                    if (row.checked) {
                        button.setBackgroundResource(R.drawable.bg_button_primary)
                        button.setTextColor(requireContext().getColor(R.color.tv_text_on_accent))
                    } else {
                        button.setBackgroundResource(R.drawable.bg_button_secondary)
                        button.setTextColor(requireContext().getColor(R.color.tv_text_primary))
                    }
                    button.setOnClickListener { onSeriesAudioChosen(view, row.option) }
                }
                list.addView(button)
            }
            wireDetailsFocus(view)
            if (restoreOptionId != null) {
                val restored = (0 until list.childCount)
                    .map { list.getChildAt(it) }
                    .firstOrNull { it.tag == restoreOptionId }
                restored?.requestFocus()
            }
            (activity as? MainActivity)?.revealTitleFocus(view)
        }
    }

    private fun wireDetailsFocus(view: View) {
        val play = view.findViewById<Button>(R.id.details_play)
        val restart = view.findViewById<View>(R.id.details_restart)
        val trailer = view.findViewById<Button>(R.id.details_trailer)
        val bookmark = view.findViewById<Button>(R.id.details_bookmark)
        val download = view.findViewById<Button>(R.id.details_download)
        val delete = view.findViewById<Button>(R.id.details_delete)
        val list = view.findViewById<LinearLayout>(R.id.details_audio_choices)
        val episodes = view.findViewById<LinearLayout>(R.id.details_episodes)
        val playShown = play.visibility == View.VISIBLE
        val restartShown = playShown && restart.visibility == View.VISIBLE
        val trailerShown = trailer.visibility == View.VISIBLE
        val count = if (list.visibility == View.VISIBLE) list.childCount else 0
        val first = if (count > 0) list.getChildAt(0) else null
        val last = if (count > 0) list.getChildAt(count - 1) else null
        for (index in 0 until count) {
            val child = list.getChildAt(index)
            child.nextFocusUpId = if (index == 0) View.NO_ID else list.getChildAt(index - 1).id
            child.nextFocusDownId = if (index == count - 1) View.NO_ID else list.getChildAt(index + 1).id
        }
        if (first != null && trailerShown) {
            trailer.nextFocusDownId = first.id
            first.nextFocusUpId = trailer.id
        } else if (trailerShown) {
            trailer.nextFocusDownId = if (playShown) play.id else bookmark.id
        }
        val episode = if (episodes.visibility == View.VISIBLE) firstEpisodePlay(episodes) else null
        if (playShown) {
            play.nextFocusUpId = last?.id ?: if (trailerShown) trailer.id else View.NO_ID
            play.nextFocusRightId = if (restartShown) restart.id else View.NO_ID
            if (last != null) last.nextFocusDownId = play.id
            bookmark.nextFocusUpId = play.id
            download.nextFocusUpId = play.id
            delete.nextFocusUpId = play.id
            if (restartShown) {
                restart.nextFocusUpId = play.nextFocusUpId
                restart.nextFocusLeftId = play.id
                restart.nextFocusDownId = bookmark.id
            }
        } else if (last != null) {
            last.nextFocusDownId = bookmark.id
            bookmark.nextFocusUpId = last.id
            download.nextFocusUpId = last.id
            delete.nextFocusUpId = last.id
        }
        if (!playShown && episode != null) {
            val above = when {
                bookmark.visibility == View.VISIBLE -> bookmark.id
                last != null -> last.id
                trailerShown -> trailer.id
                else -> View.NO_ID
            }
            EpisodeListView.attachAbove(episodes, above)
            if (bookmark.visibility == View.VISIBLE) bookmark.nextFocusDownId = episode.id
            if (download.visibility == View.VISIBLE) download.nextFocusDownId = episode.id
            if (delete.visibility == View.VISIBLE) delete.nextFocusDownId = episode.id
            if (bookmark.visibility != View.VISIBLE && last != null) last.nextFocusDownId = episode.id
        }
    }

    private fun firstEpisodePlay(root: View): View? {
        if (EpisodeListView.isEpisodePlay(root) && root.visibility == View.VISIBLE && root.isFocusable) {
            return root
        }
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                firstEpisodePlay(root.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    private fun onFilmAudioPlay(view: View, option: AudioOption) {
        val index = TitleAudioOptions.memberIndex(
            members,
            option.language,
            selectedIndex,
            ::isMemberPlayable,
        )
        if (index != selectedIndex) {
            selectedIndex = index
            bindMember(view, members[index])
            val container = view.findViewById<LinearLayout>(R.id.details_alternates_container)
            if (container.visibility == View.VISIBLE) markChosenRows(container)
            loadSeries(view, members[index])
        }
        viewLifecycleOwner.lifecycleScope.launch {
            if (!isAdded) return@launch
            startFilmPlayback(option, fromStart = false)
        }
    }

    private fun onSeriesAudioChosen(view: View, option: AudioOption) {
        val app = TvApplication.from(requireContext())
        app.titleAudioMemory.save(audioKeys(), option)
        val index = TitleAudioOptions.memberIndex(
            members,
            option.language,
            selectedIndex,
            ::isMemberPlayable,
        )
        if (index != selectedIndex) {
            selectedIndex = index
            bindMember(view, members[index])
            val container = view.findViewById<LinearLayout>(R.id.details_alternates_container)
            if (container.visibility == View.VISIBLE) markChosenRows(container)
            loadSeries(view, members[index])
            return
        }
        bindAudioChoices(view, series = true, restoreOptionId = option.id())
    }

    private fun audioKeys(): List<String> {
        val film = members.firstNotNullOfOrNull { it.filmKey?.takeIf(String::isNotBlank) }
        val hash = seriesPage?.metadata?.infoHash
        val url = members.getOrNull(selectedIndex)?.url.orEmpty()
        return TitleAudioKeys.of(film, hash, url)
    }

    private fun audioOptionLabel(option: AudioOption): String {
        val language = when (option.language) {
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
            else -> option.language
        }
        val kind = when (option.kind) {
            "dub" -> getString(R.string.track_audio_type_dub)
            "multi_voice" -> getString(R.string.track_audio_type_multi_voice)
            "two_voice" -> getString(R.string.track_audio_type_two_voice)
            "single_voice" -> getString(R.string.track_audio_type_single_voice)
            "author" -> getString(R.string.track_audio_type_author)
            "original" -> getString(R.string.track_audio_type_original)
            else -> ""
        }
        return listOf(language, kind).filter { it.isNotBlank() }.joinToString(" · ")
    }

    private fun isMemberPlayable(member: ReleaseMember): Boolean = !isMemberUnsupportedCodec(member)

    private fun isMemberUnsupportedCodec(member: ReleaseMember): Boolean =
        codecStore.unsupportedVideo(member) != null || ReleaseListCodecSplit.isUnsupported(member, advertisedDecoders)

    private fun missingCodecs(member: ReleaseMember): List<String> =
        codecStore.unsupportedVideo(member)?.let { listOf(it) }
            ?: ReleaseListCodecSplit.missingDisplayNames(member, advertisedDecoders)

    private fun formatSize(member: ReleaseMember): String {
        member.sizeBytes?.let { bytes ->
            val gb = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
            return String.format(Locale.getDefault(), "%.2f GB", gb)
        }
        member.record?.fileSizeGb?.let { gb ->
            return String.format(Locale.getDefault(), "%.2f GB", gb)
        }
        return "—"
    }

    fun currentReleaseUrl(): String {
        if (members.isEmpty()) return ""
        return members[selectedIndex.coerceIn(0, members.lastIndex)].url
    }

    fun isCurrentRelease(releaseUrl: String): Boolean {
        if (releaseUrl.isBlank() || !isAdded || isHidden || view == null) return false
        return currentReleaseUrl() == releaseUrl
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private const val ARG_MEMBERS_JSON = "members_json"
        private const val ARG_SELECTED_INDEX = "selected"
        private const val ARG_POSTER_URL = "poster_url"
        private const val ARG_DISPLAY_TITLE = "display_title"
        private const val ARG_YEAR = "year"
        private const val ARG_FROM_HISTORY = "from_history"
        private const val ARG_DOWNLOAD_HASH = "download_hash"
        private const val ARG_DOWNLOAD_NODE = "download_node"
        internal fun newInstance(
            members: List<ReleaseMember>,
            initialSelectedIndex: Int = 0,
            posterUrl: String? = null,
            displayTitle: String? = null,
            year: Int? = null,
            fromHistory: Boolean = false,
            download: DownloadId? = null,
        ): ReleaseDetailsFragment {
            val payload = json.encodeToString(ListSerializer(ReleaseMember.serializer()), members)
            return ReleaseDetailsFragment().apply {
                arguments = bundleOf(
                    ARG_MEMBERS_JSON to payload,
                    ARG_SELECTED_INDEX to initialSelectedIndex.coerceIn(0, (members.size - 1).coerceAtLeast(0)),
                    ARG_POSTER_URL to posterUrl,
                    ARG_DISPLAY_TITLE to displayTitle,
                    ARG_YEAR to year,
                    ARG_FROM_HISTORY to fromHistory,
                    ARG_DOWNLOAD_HASH to download?.hash,
                    ARG_DOWNLOAD_NODE to download?.node,
                )
            }
        }
    }
}
