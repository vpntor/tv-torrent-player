package org.tvtorrentplayer.tv.ui.playback

import org.tvtorrentplayer.tv.diagnostic
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import org.tvtorrentplayer.tv.playback.tracks.AudioContinuity
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import coil.load
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.codec.VideoProfile
import org.tvtorrentplayer.tv.playback.tracks.VideoTrackSelector
import org.tvtorrentplayer.tv.data.LanguageNames
import org.tvtorrentplayer.tv.network.NormalizedRecord
import org.tvtorrentplayer.tv.playback.Ac3DecoderFeed
import org.tvtorrentplayer.tv.playback.ExternalSubtitleResolver
import java.io.File
import org.tvtorrentplayer.tv.playback.LocalStreamServer
import org.tvtorrentplayer.tv.playback.PlaybackChipState
import org.tvtorrentplayer.tv.playback.PlaybackExtractors
import org.tvtorrentplayer.tv.playback.PlaybackRemote
import org.tvtorrentplayer.tv.playback.PlaybackTransport
import org.tvtorrentplayer.tv.playback.SeekScrub
import org.tvtorrentplayer.tv.playback.TransportOverlayFocus
import org.tvtorrentplayer.tv.playback.TorrentEngine
import org.tvtorrentplayer.tv.playback.PlaybackTuning
import org.tvtorrentplayer.tv.playback.PlaybackWait
import org.tvtorrentplayer.tv.playback.PlaybackReadBudget
import org.tvtorrentplayer.tv.playback.TorrentPlaybackCoordinator
import org.tvtorrentplayer.tv.playback.TorrentPlaybackLabel
import org.tvtorrentplayer.tv.playback.TorrentPlaySession
import org.tvtorrentplayer.tv.playback.tracks.AudioTrackLabel
import org.tvtorrentplayer.tv.playback.tracks.ContainerAudioDescriptor
import org.tvtorrentplayer.tv.playback.tracks.PlaybackCodecRule
import org.tvtorrentplayer.tv.playback.tracks.FallbackKind
import org.tvtorrentplayer.tv.playback.tracks.isCommentaryLabel
import org.tvtorrentplayer.tv.playback.tracks.FallbackNoticeSpec
import org.tvtorrentplayer.tv.playback.tracks.Iso639
import org.tvtorrentplayer.tv.playback.tracks.Media3TracksMapper
import org.tvtorrentplayer.tv.playback.tracks.SubtitlePolicy
import org.tvtorrentplayer.tv.playback.tracks.TrackSelectionPolicy
import org.tvtorrentplayer.tv.playback.tracks.TrackStableIds
import org.tvtorrentplayer.tv.playback.tracks.UserTrackOverride
import org.tvtorrentplayer.tv.ui.details.ReleaseDetailsModel
import org.tvtorrentplayer.tv.ui.details.TitleAudioOptions
import org.tvtorrentplayer.tv.search.ReleaseMember

@OptIn(UnstableApi::class)
class PlaybackVideoFragment : Fragment() {

    private var player: ExoPlayer? = null
    private var trackSelector: DefaultTrackSelector? = null
    private var coordinator: TorrentPlaybackCoordinator? = null
    private var playerView: androidx.media3.ui.PlayerView? = null
    private var statusChip: TextView? = null
    private var fallbackBanner: TextView? = null
    private var bufferBar: ProgressBar? = null
    private var loadingBackdrop: View? = null
    private var stallPanel: View? = null
    private var stallPrimary: Button? = null
    private var stallSecondary: Button? = null
    private var startBufferSatisfied = false
    private var reserveStartedMs = 0L
    private var reserveWaitSeconds = 0L
    private var recoveringBuffer = false
    private var localFilePlayback = false
    private var userRequestedPause = false
        set(value) {
            field = value
            coordinator?.viewerPaused = value
        }

    private var record: NormalizedRecord? = null
    private var preferredLanguages: List<String> = emptyList()
    private var preferredAudioType: String? = null
    private var releaseKey: String = ""
    private var streamUrl: String = ""
    private var torrentSession: TorrentPlaySession? = null
    private var streamServer: LocalStreamServer? = null

    private val policy = TrackSelectionPolicy()
    private var userOverride: UserTrackOverride? = null
    private var excludedAudioIds = mutableSetOf<String>()
    private var advertisedMimes: Set<String> = emptySet()
    private var codecBlocked = false
    private var audioRecoveryAttempts = 0
    private var tracksApplied = false
    private var holdDialogueAudio = false
    private var seenAudioCount = 0
    private var lastTracks: Tracks? = null
    private var pinnedAudio: ContainerAudioDescriptor? = null
    private var chipJob: kotlinx.coroutines.Job? = null
    private var repairCount = 0
    private var lastRepairAt = -1L
    private var restoringAudio = false
    private var currentAudioId: String? = null
    private var currentTextId: String? = null
    private var subtitlesOff = false
    private var trackPicker: PlaybackTrackPicker? = null
    private var audioHint: TextView? = null
    private var audioHintUntil = 0L
    private var pendingManualAudio: String? = null
    private var audioHintText: String? = null
    private var transportRoot: View? = null
    private var transportState: TextView? = null
    private var transportClock: TextView? = null
    private var transportProgress: ProgressBar? = null
    private var transportMeta: TextView? = null
    private var transportCoverage: TextView? = null
    private val percentFormat by lazy {
        java.text.NumberFormat.getPercentInstance(resources.configuration.locales[0]).apply {
            maximumFractionDigits = 1
        }
    }
    private var detailsButton: ImageButton? = null
    private var detailsFocusArmed = false
    private var timelineFocusToken = 0
    private var transportPreview = false
    private var lastChip: PlaybackChipState? = null
    private var transportEngaged = false
    private var transportResumeAt: Long? = null
    private var transportWasShown = false
    private var lastFilmClockLog: String? = null
    private val bannerHandler = Handler(Looper.getMainLooper())
    private val hideFallback = Runnable { fallbackBanner?.visibility = View.GONE }
    private var playbackEngine: TorrentEngine? = null
    private var externalSubtitleFileIndexes: Set<Int> = emptySet()
    private var bufferingOverlay: View? = null
    private var bufferingDetail: TextView? = null
    private var scrubPreview: SeekScrub.Preview = SeekScrub.Preview.idle()
    private val scrubCommit = Runnable { commitScrub(playAfter = player?.playWhenReady != false, fromQuietPeriod = true) }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_playback_video, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        playerView = view.findViewById(R.id.playback_player_view)
        statusChip = view.findViewById(R.id.playback_status_chip)
        statusChip?.setText(R.string.playback_state_starting)
        audioHint = view.findViewById(R.id.playback_audio_hint)
        fallbackBanner = view.findViewById(R.id.playback_fallback_banner)
        bufferBar = view.findViewById(R.id.playback_buffer_progress)
        loadingBackdrop = view.findViewById(R.id.playback_loading_backdrop)
        stallPanel = view.findViewById(R.id.playback_stall_panel)
        stallPrimary = view.findViewById(R.id.playback_stall_primary)
        stallSecondary = view.findViewById(R.id.playback_stall_secondary)
        val poster = arguments?.getString(ARG_POSTER)
        val title = ReleaseDetailsModel.couchTitle(arguments?.getString(ARG_TITLE))
        view.findViewById<TextView>(R.id.playback_title).text = title
        transportRoot = view.findViewById(R.id.playback_transport)
        transportState = view.findViewById(R.id.playback_transport_state)
        transportClock = view.findViewById(R.id.playback_transport_clock)
        transportProgress = view.findViewById(R.id.playback_transport_progress)
        transportMeta = view.findViewById(R.id.playback_transport_meta)
        transportCoverage = view.findViewById(R.id.playback_transport_coverage)
        detailsButton = view.findViewById(R.id.playback_transport_details)
        bufferingOverlay = view.findViewById(R.id.playback_buffering)
        bufferingDetail = view.findViewById(R.id.playback_buffering_detail)
        transportProgress?.isFocusable = true
        transportProgress?.isFocusableInTouchMode = true
        transportProgress?.isFocusedByDefault = true
        transportClock?.isFocusable = true
        transportClock?.isFocusableInTouchMode = true
        detailsButton?.isFocusableInTouchMode = true
        detailsButton?.isFocusedByDefault = false
        detailsButton?.setOnClickListener {
            (activity as? PlaybackActivity)?.returnToTitleDetails()
        }
        detailsButton?.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) return@setOnFocusChangeListener
            if (TransportOverlayFocus.keepDetailsFocus(detailsFocusArmed, scrubPreview.active)) {
                return@setOnFocusChangeListener
            }
            val token = timelineFocusToken
            detailsButton?.post {
                if (token != timelineFocusToken) return@post
                if (TransportOverlayFocus.keepDetailsFocus(detailsFocusArmed, scrubPreview.active)) return@post
                focusTimeline()
            }
        }
        view.findViewById<TextView>(R.id.playback_transport_title).text = title
        bannerHandler.post(transportTick)
        poster?.let { url ->
            view.findViewById<android.widget.ImageView>(R.id.playback_poster).load(url)
        }
        trackPicker = PlaybackTrackPicker(view, requireContext()) { item ->
            onManualTrackPick(item)
        }
    }

    fun startPlayback(
        streamUrl: String,
        coord: TorrentPlaybackCoordinator,
        member: ReleaseMember,
        session: TorrentPlaySession,
        server: LocalStreamServer,
        engine: TorrentEngine,
        preferredLanguages: List<String>,
        releaseKey: String,
        userOverride: UserTrackOverride?,
        resumePositionMs: Long = 0L,
        preferredAudioType: String? = null,
    ) {
        diagnostic { android.util.Log.i("PlaybackVideo", "Starting playback") }
        this.streamUrl = streamUrl
        this.torrentSession = session
        this.streamServer = server
        this.record = TitleAudioOptions.playbackRecord(member.titleRaw, member.record)
        this.preferredLanguages = preferredLanguages
        this.preferredAudioType = preferredAudioType?.takeIf { it.isNotBlank() }
        this.releaseKey = releaseKey
        this.userOverride = currentAudioId?.let { UserTrackOverride(it, currentTextId, subtitlesOff) } ?: userOverride
        localFilePlayback = false
        tracksApplied = false
        codecBlocked = false
        startBufferSatisfied = false
        playerView?.visibility = View.VISIBLE
        holdDialogueAudio = false
        seenAudioCount = 0
        playbackEngine = engine
        coordinator = coord
        coord.viewerPaused = userRequestedPause
        reserveStartedMs = 0L
        reserveWaitSeconds = 0L
        recoveringBuffer = false
        val context = requireContext()
        Ac3DecoderFeed.arm(if (session.onRemovableStorage) null else File(context.cacheDir, "ac3-fed.ac3"))
        advertisedMimes = runCatching {
            TvApplication.from(context).codecCapabilitiesStore.getOrProbeBlocking().mimeTypes
        }.getOrDefault(emptySet())
        val renderers: RenderersFactory = DefaultRenderersFactory(context).apply {

            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
        }
        val selector = VideoTrackSelector(context)

        val ordered = (listOfNotNull(pinnedAudio?.languageTag) + preferredLanguages)
            .filter { it.isNotBlank() }.distinct()
        if (ordered.isNotEmpty()) {
            selector.parameters = selector.parameters.buildUpon()
                .setPreferredAudioLanguages(*ordered.toTypedArray()).build()
        }
        trackSelector = selector
        val http = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs((PlaybackTuning.STREAM_READ_TIMEOUT_MS + 20_000L).toInt())
        val exo = ExoPlayer.Builder(context, renderers)
            .setTrackSelector(selector)
            .setLoadControl(DefaultLoadControl.Builder()

                .setBufferDurationsMs(
                    20_000, 45_000,
                    PlaybackTuning.START_BUFFER_SECONDS * 1_000,
                    PlaybackTuning.REBUFFER_RECOVER_SECONDS * 1_000,
                )
                .setTargetBufferBytes(PlaybackReadBudget.playerBytes(Runtime.getRuntime().maxMemory()))
                .build())
            .setMediaSourceFactory(DefaultMediaSourceFactory(http, PlaybackExtractors.factory()))
            .build()
        player = exo
        playerView?.player = exo
        val urls = server.playbackUrls(streamUrl)
        val items = urls.mapIndexed { index, url ->
            if (index == 0) buildMediaItem(url, record, session, server)
            else MediaItem.Builder().setUri(url).build()
        }
        diagnostic { android.util.Log.i("PlaybackVideo", "playlist n=${items.size}") }
        exo.setMediaItems(items)
        diagnostic { android.util.Log.i("PlaybackVideo", "preparing player") }
        exo.prepare()
        exo.playWhenReady = false
        if (resumePositionMs > 0L) {
            startBufferSatisfied = false
            exo.seekTo(0, resumePositionMs)
        }
        (activity as? PlaybackActivity)?.onReplacementPlayer()
        coord.attachPlayer(exo)
        exo.addListener(object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                if (player === exo && !tracks.groups.isEmpty()) onPlayerTracksChanged(tracks)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (player !== exo) return
                if (!localFilePlayback && playbackState == Player.STATE_BUFFERING &&
                    exo.playWhenReady && startBufferSatisfied && !userRequestedPause &&
                    exo.currentPosition > 0L && !scrubPreview.active &&
                    (coordinator?.diskWaitSeconds(exo.currentPosition, exo.duration) ?: 0L) > 0L) {

                    startBufferSatisfied = false
                    reserveStartedMs = 0L
                    recoveringBuffer = true
                    exo.playWhenReady = false
                }
                if (playbackState == Player.STATE_READY) {
                    loadingBackdrop?.visibility = View.GONE
                    if (!codecBlocked && !tracksApplied) {
                        lastTracks?.let { applyTrackPolicy(it) }
                    }
                    maybeStartAfterBuffer(exo)
                }
                updateBufferingOverlay()
            }

            override fun onPlayerError(error: PlaybackException) {
                if (player !== exo || activity?.isFinishing != false) return
                notePlayerError(error)
                updateBufferingOverlay()
                if (codecBlocked || blockRejectedVideo(error)) return
                val act = activity as? PlaybackActivity
                val transient = (error as? ExoPlaybackException)?.type == ExoPlaybackException.TYPE_SOURCE &&
                    (error.errorCode in 2000..2009 || error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED)
                val audioSink = error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED
                if (audioSink || (transient && !localFilePlayback)) {
                    val at = exo.currentPosition
                    if (at - lastRepairAt > 60_000L) repairCount = 0
                    if (repairCount < 2) {
                        repairCount++
                        lastRepairAt = at
                        bannerHandler.postDelayed({
                            if (player === exo && exo.playerError === error && !retryInPlace(at)) {
                                act?.showFatal(R.string.error_playback_generic, true)
                            }
                        }, 750L * repairCount)
                        return
                    }
                }
                val mime = (error as? ExoPlaybackException)?.rendererFormat?.sampleMimeType
                val decoderFailed = error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED
                val audioRenderer = (error as? ExoPlaybackException)?.rendererName
                    ?.contains("Audio", ignoreCase = true) == true
                if (decoderFailed && (mime?.startsWith("audio/") == true || (mime == null && audioRenderer))) {
                    val heard = lastTracks
                    val failed = heard?.let { Media3TracksMapper.extractContainerAudio(it) }
                        ?.find { it.stableId == currentAudioId }
                    if (heard != null && failed != null && !isCommentaryLabel(failed.label)) {
                        playWithoutDialogueAudio(heard, failed)
                        val pos = exo.currentPosition
                        if (exo.playerError != null) {
                            exo.prepare()
                            if (pos > 0L) exo.seekTo(pos)
                        }
                        tracksApplied = true
                        refreshPicker(heard)
                        if (!userRequestedPause) {
                            startBufferSatisfied = true
                            exo.playWhenReady = true
                        }
                        return
                    }
                    if (currentAudioId != null) {
                        excludedAudioIds.add(currentAudioId!!)
                    }
                    this@PlaybackVideoFragment.userOverride =
                        this@PlaybackVideoFragment.userOverride?.takeIf { it.audioStableId !in excludedAudioIds }
                    val tracksNow = lastTracks
                    val audio = tracksNow?.let { Media3TracksMapper.extractContainerAudio(it) }.orEmpty()
                    val considered = audio.filter { it.stableId !in excludedAudioIds }
                    if (audio.isNotEmpty() && considered.isEmpty()) {
                        if (audio.none { PlaybackCodecRule.isDecodable(it.codecMime, advertisedMimes) }) {
                            blockForMissingCodecs(audio.map { PlaybackCodecRule.displayName(it.codecMime) })
                        } else {
                            act?.showFatal(R.string.error_playback_generic, true)
                        }
                        return
                    }
                    val videoMimes = tracksNow?.let { Media3TracksMapper.extractVideoMimes(it) }.orEmpty()
                    val verdict = PlaybackCodecRule.decide(
                        videoMimes,
                        considered.map { it.codecMime },
                        advertisedMimes,
                    )
                    if (verdict is PlaybackCodecRule.Verdict.Play &&
                        verdict.playableAudioMimes.isNotEmpty() &&
                        tracksNow != null &&
                        audioRecoveryAttempts < 4
                    ) {
                        audioRecoveryAttempts++
                        tracksApplied = false
                        applyTrackPolicy(tracksNow)
                        exo.prepare()
                        if (!userRequestedPause) {
                            exo.playWhenReady = true
                        }
                        return
                    }
                    if (verdict is PlaybackCodecRule.Verdict.Blocked) {
                        blockForMissingCodecs(verdict.missingCodecNames)
                        return
                    }
                    if (mime != null && !PlaybackCodecRule.isDecodable(mime, advertisedMimes)) {
                        blockForMissingCodecs(listOf(PlaybackCodecRule.displayName(mime)))
                        return
                    }
                }
                if (decoderFailed && mime != null && !PlaybackCodecRule.isDecodable(mime, advertisedMimes)) {
                    blockForMissingCodecs(listOf(PlaybackCodecRule.displayName(mime)))
                } else {
                    act?.showFatal(R.string.error_playback_generic, true)
                }
            }
        })
        chipJob?.cancel()
        chipJob = viewLifecycleOwner.lifecycleScope.launch {
            coord.chip.collectLatest { chip ->
                lastChip = chip
                renderStartupBuffer(chip)
                updateBufferingOverlay()
                maybeStartAfterBuffer(exo)
            }
        }
    }

    fun startLocalFile(
        file: File,
        resumePositionMs: Long,
        languages: List<String> = emptyList(),
        audioType: String? = null,
        key: String = "",
        savedSelection: UserTrackOverride? = null,
    ) {
        releaseKey = key
        userOverride = savedSelection
        tracksApplied = false
        codecBlocked = false
        startBufferSatisfied = false
        localFilePlayback = true
        holdDialogueAudio = false
        seenAudioCount = 0
        if (languages.isNotEmpty()) preferredLanguages = languages
        if (!audioType.isNullOrBlank()) preferredAudioType = audioType
        val context = requireContext()
        advertisedMimes = runCatching {
            TvApplication.from(context).codecCapabilitiesStore.getOrProbeBlocking().mimeTypes
        }.getOrDefault(emptySet())
        val renderers: RenderersFactory = DefaultRenderersFactory(context).apply {

            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
        }
        val selector = VideoTrackSelector(context)

        val ordered = (listOfNotNull(pinnedAudio?.languageTag) + preferredLanguages)
            .filter { it.isNotBlank() }.distinct()
        if (ordered.isNotEmpty()) {
            selector.parameters = selector.parameters.buildUpon()
                .setPreferredAudioLanguages(*ordered.toTypedArray()).build()
        }
        trackSelector = selector
        val exo = ExoPlayer.Builder(context, renderers)
            .setTrackSelector(selector)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(DefaultDataSource.Factory(context), PlaybackExtractors.factory()),
            )
            .build()
        player = exo
        playerView?.player = exo
        exo.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
        exo.prepare()
        exo.playWhenReady = false
        if (resumePositionMs > 0L) {
            startBufferSatisfied = false
            exo.seekTo(resumePositionMs)
        }
        (activity as? PlaybackActivity)?.onReplacementPlayer()
        exo.addListener(object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                if (player === exo && !tracks.groups.isEmpty()) onPlayerTracksChanged(tracks)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (player !== exo) return
                if (playbackState == Player.STATE_READY) {
                    loadingBackdrop?.visibility = View.GONE
                    if (!codecBlocked && !tracksApplied) {
                        lastTracks?.let { applyTrackPolicy(it) }
                    }
                    maybeStartAfterBuffer(exo)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (player !== exo || activity?.isFinishing != false) return
                notePlayerError(error)
                if (codecBlocked || blockRejectedVideo(error)) return
                val mime = (error as? ExoPlaybackException)?.rendererFormat?.sampleMimeType
                if (mime != null && !PlaybackCodecRule.isDecodable(mime, advertisedMimes)) {
                    blockForMissingCodecs(listOf(PlaybackCodecRule.displayName(mime)))
                } else {
                    (activity as? PlaybackActivity)?.showFatal(R.string.error_playback_generic, true)
                }
            }
        })
    }

    private fun buildMediaItem(
        videoUrl: String,
        record: NormalizedRecord?,
        session: TorrentPlaySession,
        server: LocalStreamServer,
    ): MediaItem {
        val subs = ExternalSubtitleResolver.matchExternalFiles(
            session.torrentInfo,
            record?.subtitleTracks.orEmpty(),
        )
        externalSubtitleFileIndexes = subs.map { it.fileIndex }.toSet()
        val subConfigs = subs.map { sub ->
            val token = server.registerSubtitleFile(sub.fileIndex, sub.mimeType)
            val subUri = server.subtitleUrl(videoUrl, token)
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(subUri))
                .setMimeType(sub.mimeType)
                .setLanguage(sub.language)
                .build()
        }
        return MediaItem.Builder()
            .setUri(videoUrl)
            .setSubtitleConfigurations(subConfigs)
            .build()
    }

    private fun onPlayerTracksChanged(tracks: Tracks) {
        lastTracks = tracks
        if (codecBlocked) return
        val videos = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }

        if (videos.none { it.isSelected } && videos.any { group ->
                (0 until group.length).any { i ->
                    val format = group.getTrackFormat(i)
                    !group.isTrackSupported(i) && VideoProfile.isHigh10(format.sampleMimeType, format.codecs)
                }
            }
        ) {
            blockForMissingCodecs(listOf(VideoProfile.HIGH_10), rejectedVideo = true)
            return
        }
        if (holdDialogueAudio) {
            refreshPicker(tracks)
            return
        }
        val audio = Media3TracksMapper.extractContainerAudio(tracks)
        val pin = pinnedAudio
        val desired = pin?.let { AudioContinuity.match(it, audio) }
        if (desired != null && desired.stableId !in excludedAudioIds) {
            currentAudioId = desired.stableId
            userOverride = UserTrackOverride(desired.stableId, currentTextId, subtitlesOff)
            val playing = Media3TracksMapper.selectedAudioStableId(tracks)
            if (playing == desired.stableId) restoringAudio = false
            if (tracksApplied && playing != desired.stableId && !restoringAudio &&
                tracks.groups[desired.groupIndex].isTrackSupported(desired.trackIndexInGroup)) {
                restoringAudio = true
                trackSelector?.let { Media3TracksMapper.applyAudioSelection(it, tracks, desired.stableId) }
                return
            }
        }
        if (silenceIfCommentaryReplacedDialogue(tracks)) return
        val grew = audio.size > seenAudioCount
        seenAudioCount = audio.size
        if (!tracksApplied || excludedAudioIds.isNotEmpty() || (audio.isNotEmpty() && currentAudioId == null)) {
            applyTrackPolicy(tracks)
            return
        }
        val current = audio.find { it.stableId == currentAudioId }
        val dialogueArrived = audio.any { track ->
            !isCommentaryLabel(track.label) &&
                preferredLanguages.any { Iso639.languagesMatch(it, track.languageTag) || Iso639.languagesMatch(it, Iso639.fromLabel(track.label)) }
        }
        if (grew && current != null && isCommentaryLabel(current.label) && dialogueArrived) {
            tracksApplied = false
            applyTrackPolicy(tracks)
            return
        }
        refreshPicker(tracks)
        player?.let { maybeStartAfterBuffer(it) }
    }

    private fun silenceIfCommentaryReplacedDialogue(tracks: Tracks): Boolean {
        val wantedId = currentAudioId ?: return false
        val audio = Media3TracksMapper.extractContainerAudio(tracks)
        val wanted = audio.find { it.stableId == wantedId } ?: return false
        if (isCommentaryLabel(wanted.label)) return false
        val playingId = Media3TracksMapper.selectedAudioStableId(tracks) ?: return false
        if (playingId == wantedId) return false
        val playing = audio.find { it.stableId == playingId } ?: return false
        if (!isCommentaryLabel(playing.label)) return false
        playWithoutDialogueAudio(tracks, wanted)
        return true
    }

    private fun applyTrackPolicy(tracks: Tracks) {
        if (codecBlocked) return
        if (trackSelector == null) return
        val videoMimes = Media3TracksMapper.extractVideoMimes(tracks)
        val containerAudio = Media3TracksMapper.extractContainerAudio(tracks)
        val containerText = Media3TracksMapper.extractContainerText(tracks)
        val considered = containerAudio.filter { it.stableId !in excludedAudioIds }
        if (containerAudio.isNotEmpty() && considered.isEmpty()) {
            blockForMissingCodecs(containerAudio.map { PlaybackCodecRule.displayName(it.codecMime) })
            return
        }
        val verdict = PlaybackCodecRule.decide(
            videoMimes,
            considered.map { it.codecMime },
            advertisedMimes,
        )
        when (verdict) {
            PlaybackCodecRule.Verdict.Incomplete -> return
            is PlaybackCodecRule.Verdict.Blocked -> {
                blockForMissingCodecs(verdict.missingCodecNames)
                return
            }
            is PlaybackCodecRule.Verdict.Play -> {
                selectPlayableVideo(tracks, verdict.playableVideoMimes.toSet())
                if (considered.isEmpty()) {
                    if (player?.playbackState != Player.STATE_READY) return
                    diagnostic {
                        android.util.Log.i(
                            "PlaybackVideo",
                            "codec play video=${verdict.playableVideoMimes.joinToString()} audio=none",
                        )
                    }
                    tracksApplied = true
                    refreshPicker(tracks)
                    player?.let { maybeStartAfterBuffer(it) }
                    return
                }
                val playableMimes = verdict.playableAudioMimes.toSet()
                val playableAudio = considered.filter { desc ->
                    PlaybackCodecRule.normalizeMime(desc.codecMime) in playableMimes
                }
                if (playableAudio.isEmpty()) {
                    blockForMissingCodecs(considered.map { PlaybackCodecRule.displayName(it.codecMime) })
                    return
                }
                applyPlayableAudio(tracks, containerAudio, containerText, considered, verdict)
            }
        }
    }

    private fun applyPlayableAudio(
        tracks: Tracks,
        containerAudio: List<ContainerAudioDescriptor>,
        containerText: List<org.tvtorrentplayer.tv.playback.tracks.ContainerTextDescriptor>,
        candidates: List<ContainerAudioDescriptor>,
        verdict: PlaybackCodecRule.Verdict.Play,
    ) {
        val selector = trackSelector ?: return
        diagnostic {
            android.util.Log.i(
                "PlaybackVideo",
                "codec play video=${verdict.playableVideoMimes.joinToString()} audio=${verdict.playableAudioMimes.joinToString()}",
            )
        }

        val audioOutcome = policy.selectAudio(
            preferredLanguages = preferredLanguages,
            record = record,
            containerAudio = candidates,
            userOverride = userOverride,
            excludedAudioStableIds = excludedAudioIds,
            preferredAudioType = preferredAudioType,
        )
        val audioId = audioOutcome.audioStableId
        diagnostic {
            android.util.Log.i(
                "PlaybackVideo",
                "audio pick id=$audioId notice=${audioOutcome.fallbackNotice?.kind} " +
                    "langs=$preferredLanguages type=$preferredAudioType " +
                    "containers=${candidates.joinToString { "${it.languageTag ?: "-"}:${it.label ?: "-"}" }}",
            )
        }
        currentAudioId = audioId
        val chosen = candidates.find { it.stableId == audioId }
        if (chosen != null && pinnedAudio == null) pinnedAudio = chosen
        val playableMimes = verdict.playableAudioMimes.mapNotNull { PlaybackCodecRule.normalizeMime(it) }.toSet()
        val chosenMime = PlaybackCodecRule.normalizeMime(chosen?.codecMime)
        val unplayableDialogue = chosen?.takeIf {
            !isCommentaryLabel(it.label) && (chosenMime == null || chosenMime !in playableMimes)
        }
        if (unplayableDialogue != null) {
            playWithoutDialogueAudio(tracks, unplayableDialogue)
        } else {
            holdDialogueAudio = false
            Media3TracksMapper.applyAudioSelection(selector, tracks, audioId)
            val policySubId = audioOutcome.textStableId?.takeIf { id ->
                containerText.any { it.stableId == id }
            }
            val subPick = if (policySubId != null && audioOutcome.subtitlesEnabled) {
                org.tvtorrentplayer.tv.playback.tracks.AutoSubtitlePick(
                    policySubId,
                    true,
                )
            } else {
                SubtitlePolicy.resolveSubtitleAfterAudioPick(
                    preferredLanguages,
                    audioId,
                    containerAudio,
                    record,
                    containerText,
                    userOverride,
                )
            }
            currentTextId = subPick.textStableId
            subtitlesOff = !subPick.enabled
            Media3TracksMapper.applyTextSelection(selector, tracks, subPick.textStableId, subPick.enabled)
            if (subPick.enabled) {
                maybeElevateExternalSubtitles(session = torrentSession)
            }
        }

        if (unplayableDialogue == null) {
            audioOutcome.fallbackNotice?.let { showFallbackNotice(it) }
        }
        tracksApplied = true
        refreshPicker(tracks)
        player?.let { maybeStartAfterBuffer(it) }
    }

    private fun playWithoutDialogueAudio(tracks: Tracks, track: ContainerAudioDescriptor) {
        holdDialogueAudio = true
        val selector = trackSelector ?: return
        selector.parameters = selector.parameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .build()
        showSkippedAudio(track)
        val subLang = preferredLanguages.firstOrNull {
            SubtitlePolicy.pickFullOrSdhInLanguage(it, record, Media3TracksMapper.extractContainerText(tracks)) != null
        }
        val subId = subLang?.let {
            SubtitlePolicy.pickFullOrSdhInLanguage(it, record, Media3TracksMapper.extractContainerText(tracks))
        }
        if (subId != null) {
            currentTextId = subId
            subtitlesOff = false
            Media3TracksMapper.applyTextSelection(selector, tracks, subId, true)
        }
    }

    private fun showSkippedAudio(track: ContainerAudioDescriptor) {
        val name = PlaybackCodecRule.displayName(track.codecMime)
        fallbackBanner?.text = getString(R.string.playback_audio_skipped, name)
        fallbackBanner?.visibility = View.VISIBLE
    }

    private fun showFallbackNotice(spec: FallbackNoticeSpec) {
        val ctx = context ?: return
        val msg = when (spec.kind) {
            FallbackKind.ORIGINAL_WITH_SUBS -> {
                val audioLang = LanguageNames.displayName(ctx, spec.audioLanguage)
                val subLang = LanguageNames.displayName(ctx, spec.subtitleLanguage)
                getString(R.string.playback_fallback_original_subs, audioLang, subLang)
            }
            FallbackKind.CONTAINER_DEFAULT -> {
                val lang = LanguageNames.displayName(ctx, spec.audioLanguage)
                getString(R.string.playback_fallback_container, lang)
            }
        }
        fallbackBanner?.text = msg
        fallbackBanner?.visibility = View.VISIBLE
        bannerHandler.removeCallbacks(hideFallback)
        bannerHandler.postDelayed(hideFallback, TrackSelectionPolicy.FALLBACK_NOTICE_MS)
    }

    private fun availableAudio(tracks: Tracks, track: ContainerAudioDescriptor): Boolean =
        track.stableId !in excludedAudioIds &&
            tracks.groups[track.groupIndex].isTrackSupported(track.trackIndexInGroup)

    private fun refreshPicker(tracks: Tracks) {
        val audio = Media3TracksMapper.extractContainerAudio(tracks)
        val selected = Media3TracksMapper.selectedAudioStableId(tracks)
        val playable = audio.filter { availableAudio(tracks, it) }
        trackPicker?.bind(
            record, audio, Media3TracksMapper.extractContainerText(tracks), selected, currentTextId,
            subtitlesOff, playable.mapTo(mutableSetOf()) { it.stableId },
        )

        if (selected != null && selected == pendingManualAudio) {
            pendingManualAudio = null
            diagnostic { android.util.Log.i("PlaybackVideo", "audio changed id=$selected positionMs=${player?.currentPosition}") }
            persistTrackPrefs()
            audioHintUntil = 0L
        }
        val active = audio.firstOrNull { it.stableId == selected && it.stableId == currentAudioId }
        val text = if (active != null && playable.size > 1) {
            val lang = LanguageNames.displayName(requireContext(), AudioTrackLabel.language(active))
            val name = AudioTrackLabel.format(active, null, null, null)
            getString(R.string.track_audio_hint, "$lang  $name")
        } else null
        if (audioHintText != text) {
            audioHintText = text
            audioHint?.text = text
            audioHintUntil = 0L
        }
    }

    private fun onManualTrackPick(item: TrackPickerItem) {
        val tracks = lastTracks ?: return
        val selector = trackSelector ?: return
        if (item.isAudio) {
            val picked = Media3TracksMapper.extractContainerAudio(tracks)
                .firstOrNull { it.stableId == item.stableId && availableAudio(tracks, it) } ?: return
            currentAudioId = picked.stableId
            pendingManualAudio = picked.stableId
            pinnedAudio = picked
            restoringAudio = false
            holdDialogueAudio = false
            fallbackBanner?.visibility = View.GONE
            userOverride = UserTrackOverride(picked.stableId, currentTextId, subtitlesOff)
            Media3TracksMapper.applyAudioSelection(selector, tracks, picked.stableId)
        } else {
            subtitlesOff = item.stableId == TrackStableIds.SUBS_OFF
            currentTextId = item.stableId.takeUnless { subtitlesOff }
            Media3TracksMapper.applyTextSelection(selector, tracks, currentTextId, !subtitlesOff)
            currentAudioId?.let { userOverride = UserTrackOverride(it, currentTextId, subtitlesOff) }
            if (!subtitlesOff) maybeElevateExternalSubtitles(torrentSession)
            if (pendingManualAudio == null) persistTrackPrefs()
        }
        closeTrackPicker()
        refreshPicker(tracks)
    }

    private fun persistTrackPrefs() {
        val choice = userOverride ?: return
        val key = releaseKey.takeIf { it.isNotBlank() } ?: return
        val app = TvApplication.from(requireContext())
        app.applicationScope.launch {
            try {
                app.trackPreferenceStore.save(key, choice.audioStableId, choice.textStableId, choice.subtitlesOff)
            } catch (e: java.io.IOException) {
                diagnostic { android.util.Log.w(TAG, "Could not remember the selected track") }
            }
        }
    }

    private fun selectPlayableVideo(tracks: Tracks, playableMimes: Set<String>) {
        val selector = trackSelector ?: return
        if (playableMimes.isEmpty()) return
        for (groupIndex in 0 until tracks.groups.size) {
            val group = tracks.groups[groupIndex]
            if (group.type != C.TRACK_TYPE_VIDEO) continue
            for (t in 0 until group.length) {
                val mime = PlaybackCodecRule.normalizeMime(group.getTrackFormat(t).sampleMimeType)
                if (mime != null && mime in playableMimes) {
                    val override = androidx.media3.common.TrackSelectionOverride(
                        group.mediaTrackGroup,
                        listOf(t),
                    )
                    selector.parameters = selector.parameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
                        .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                        .addOverride(override)
                        .build()
                    return
                }
            }
        }
    }

    private fun blockRejectedVideo(error: PlaybackException): Boolean {
        val exo = error as? ExoPlaybackException ?: return false
        if (exo.type != ExoPlaybackException.TYPE_RENDERER) return false
        val format = exo.rendererFormat ?: return false
        val label = VideoProfile.rejectedFormat(
            format.sampleMimeType, format.codecs, error.errorCode, exo.rendererFormatSupport,
        ) ?: return false
        blockForMissingCodecs(listOf(label), rejectedVideo = true)
        return true
    }

    private fun blockForMissingCodecs(names: List<String>, rejectedVideo: Boolean = false) {
        if (codecBlocked) return
        codecBlocked = true
        tracksApplied = false
        startBufferSatisfied = true
        val label = names.map { it.trim() }.filter { it.isNotBlank() && it != "unknown" }.distinct().joinToString(", ")
        diagnostic { android.util.Log.i("PlaybackVideo", "codec blocked names=$label") }
        val act = activity as? PlaybackActivity ?: return
        act.notePlaybackFailure()
        releasePlayer()
        view?.visibility = View.INVISIBLE
        act.showCodecError(label, rejectedVideo)
    }

    private fun maybeElevateExternalSubtitles(session: TorrentPlaySession?) {
        val engine = playbackEngine ?: return
        val playSession = session ?: return
        if (externalSubtitleFileIndexes.isEmpty()) return
        for (idx in externalSubtitleFileIndexes) {
            engine.elevateSubtitleFile(playSession, idx)
        }
    }

    override fun onStart() {
        super.onStart()
        player?.let { maybeStartAfterBuffer(it) }
    }

    private fun maybeStartAfterBuffer(exo: ExoPlayer) {
        if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) || player !== exo) return
        if (codecBlocked || startBufferSatisfied || userRequestedPause) return
        if (!tracksApplied) return

        if (!holdDialogueAudio && currentAudioId != null) {
            val tracks = exo.currentTracks
            val selected = Media3TracksMapper.selectedAudioStableId(tracks)
            if (selected != currentAudioId) {
                val target = Media3TracksMapper.extractContainerAudio(tracks)
                    .firstOrNull { it.stableId == currentAudioId }
                if (target != null && tracks.groups[target.groupIndex].isTrackSupported(target.trackIndexInGroup)) return
            }
        }
        if (localFilePlayback) {
            exo.playWhenReady = true
            startBufferSatisfied = true
            return
        }
        val ahead = exo.bufferedPosition - exo.currentPosition
        if (ahead >= PlaybackTuning.START_BUFFER_SECONDS * 1000 ||
            (exo.playbackState == Player.STATE_READY && !exo.isLoading && ahead > 0L)) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (reserveStartedMs == 0L) reserveStartedMs = now
            reserveWaitSeconds = PlaybackWait.extraWaitSeconds(
                coordinator?.diskWaitSeconds(exo.currentPosition, exo.duration) ?: 0L,
                now - reserveStartedMs, ahead, recoveringBuffer,
            )
            if (reserveWaitSeconds > 0L) {
                updateBufferingOverlay()
                return
            }
            reserveStartedMs = 0
            recoveringBuffer = false
            exo.playWhenReady = true
            startBufferSatisfied = true
            updateBufferingOverlay()
        }
    }

    private fun labelText(label: TorrentPlaybackLabel): String = when (label) {
        TorrentPlaybackLabel.Starting -> getString(R.string.playback_state_starting)
        TorrentPlaybackLabel.Buffering -> getString(R.string.playback_state_buffering)
        TorrentPlaybackLabel.Playing -> getString(R.string.playback_state_playing)
        TorrentPlaybackLabel.Paused -> getString(R.string.playback_state_paused)
        TorrentPlaybackLabel.StalledSlow -> getString(R.string.playback_state_slow)
        TorrentPlaybackLabel.StalledNoPeers -> getString(R.string.playback_state_no_peers)
        TorrentPlaybackLabel.Completed -> getString(R.string.playback_state_completed)
        TorrentPlaybackLabel.Error -> getString(R.string.error_playback_generic)
    }

    private var stallDismissedKey: String? = null

    fun hideStallPanel() {
        stallDismissedKey = null
        stallPanel?.visibility = View.GONE
    }

    fun showStallPanel(
        title: String,
        detail: String?,
        primary: String,
        secondary: String?,
        stickyKey: String,
    ) {
        val detailView = view?.findViewById<TextView>(R.id.playback_stall_detail)
        val dismissed = stallDismissedKey == stickyKey
        val becomingVisible = !dismissed && stallPanel?.visibility != View.VISIBLE
        if (!dismissed) {
            stallPanel?.visibility = View.VISIBLE
        }
        view?.findViewById<TextView>(R.id.playback_stall_title)?.text = title
        if (detail.isNullOrBlank()) {
            detailView?.visibility = View.GONE
        } else {
            detailView?.visibility = View.VISIBLE
            detailView?.text = detail
        }
        stallPrimary?.text = primary
        stallPrimary?.setOnClickListener {
            if (primary == getString(R.string.playback_action_wait)) {
                stallDismissedKey = stickyKey
                stallPanel?.visibility = View.GONE
            } else {
                (activity as? PlaybackActivity)?.onFindAnotherRelease()
            }
        }
        if (secondary != null) {
            stallSecondary?.visibility = View.VISIBLE
            stallSecondary?.text = secondary
            stallSecondary?.setOnClickListener {
                (activity as? PlaybackActivity)?.onFindAnotherRelease()
            }
        } else {
            stallSecondary?.visibility = View.GONE
        }
        if (becomingVisible) {
            stallPrimary?.post { stallPrimary?.requestFocus() }
        }
    }

    fun showTransportPreview() {
        transportPreview = true
        transportEngaged = true
        transportResumeAt = null
        loadingBackdrop?.visibility = View.GONE
        renderTransport()
    }

    fun seekToStart() {
        val exo = player ?: return
        if (exo.mediaItemCount > 1) exo.seekTo(0, 0L) else exo.seekTo(0L)
        if (exo.playWhenReady) noteTransportResume() else noteTransportPause()
        renderTransport()
    }

    private fun noteTransportPause() {
        transportEngaged = true
        transportResumeAt = null
    }

    private fun noteTransportResume() {
        transportEngaged = true
        transportResumeAt = android.os.SystemClock.elapsedRealtime()
    }

    private val transportTick = object : Runnable {
        override fun run() {
            if (!startBufferSatisfied) {
                player?.let { maybeStartAfterBuffer(it) }
                lastChip?.let(::renderStartupBuffer)
            }
            renderTransport()
            bannerHandler.postDelayed(this, 400)
        }
    }

    private fun renderTransport() {
        if (!isAdded) return
        val root = transportRoot ?: return
        if (transportPreview) loadingBackdrop?.visibility = View.GONE
        val exo = player
        val videoUp = transportPreview || (
            exo != null &&
                !codecBlocked &&
                exo.playbackState == Player.STATE_READY &&
                loadingBackdrop?.visibility == View.GONE
            )
        val blocked = trackPicker?.visible == true || stallPanel?.visibility == View.VISIBLE
        val paused = transportPreview || (exo != null && !exo.playWhenReady)
        val since = transportResumeAt?.let { android.os.SystemClock.elapsedRealtime() - it }
        val scrubbing = scrubPreview.active
        val show = !blocked && (
            scrubbing || (
                transportEngaged &&
                    (transportPreview || PlaybackTransport.visible(videoUp, paused, since))
                )
            )
        root.visibility = if (show) View.VISIBLE else View.GONE
        val hintAllowed = !blocked && videoUp && audioHintText != null && fallbackBanner?.visibility != View.VISIBLE
        val now = android.os.SystemClock.elapsedRealtime()
        if (hintAllowed && exo?.isPlaying == true && audioHintUntil == 0L) audioHintUntil = now + 5_000L
        audioHint?.visibility = if (hintAllowed && (show || now < audioHintUntil)) View.VISIBLE else View.GONE
        coordinator?.transportVisible = show && !localFilePlayback
        if (show && transportPreview && exo == null) {
            transportState?.text = getString(R.string.playback_state_paused)
            val previewPosition = 12 * 60_000L + 40_000L
            val previewDuration = 2 * 3_600_000L + 16 * 60_000L
            transportClock?.text = PlaybackTransport.clockText(previewPosition, previewDuration)
            transportProgress?.visibility = View.VISIBLE
            transportProgress?.max = 1000
            transportProgress?.progress = PlaybackTransport.progressPermille(previewPosition, previewDuration)
        } else if (show && exo != null) {
            val scrubbingNow = scrubPreview.active
            transportState?.text = getString(
                when {
                    scrubbingNow -> R.string.playback_state_seeking
                    paused -> R.string.playback_state_paused
                    else -> R.string.playback_state_playing
                },
            )
            val film = if (scrubbingNow) filmClockAt(exo, scrubPreview.targetMs) else filmClockNow(exo)
            val clock = PlaybackTransport.clockText(film.positionMs, film.durationMs)
            transportClock?.text = clock
            if (clock != lastFilmClockLog) {
                lastFilmClockLog = clock
                val sizes = torrentSession?.playChain?.map { it.size }.orEmpty()
                diagnostic {
                    android.util.Log.i(
                        TAG,
                        "film clock $clock window=${exo.currentPosition}/${exo.duration} " +
                            "index=${exo.currentMediaItemIndex} files=${sizes.joinToString(",")}",
                    )
                }
            }
            val bar = transportProgress
            if (film.durationMs > 0L) {
                bar?.visibility = View.VISIBLE
                bar?.max = 1000
                bar?.progress = PlaybackTransport.progressPermille(film.positionMs, film.durationMs)
            } else {
                bar?.visibility = View.GONE
            }
            renderDownload(film, scrubbingNow)
            if (!transportWasShown) {
                diagnostic { android.util.Log.i("PlaybackVideo", "transport shown paused=$paused clock=$clock") }
            }
        } else if (transportWasShown) {
            diagnostic { android.util.Log.i("PlaybackVideo", "transport hidden") }
        }
        val becameVisible = show && !transportWasShown
        transportWasShown = show
        if (!show) {
            detailsFocusArmed = false
            if (detailsButton?.hasFocus() == true) detailsButton?.clearFocus()
        } else if (becameVisible) {
            focusTimeline()
        }
        updateBufferingOverlay()
    }

    private fun renderDownload(film: PlaybackTransport.FilmClock, scrubbing: Boolean) {
        val chip = lastChip?.takeUnless { localFilePlayback }
        val coverage = chip?.coverage
        val showRate = chip != null && coverage?.permille != 1000
        transportMeta?.visibility = if (showRate) View.VISIBLE else View.GONE
        if (chip != null && showRate) {
            transportMeta?.text = resources.getQuantityString(
                R.plurals.playback_transport_meta, chip.peers,
                PlaybackTransport.rateKilobytesPerSec(chip.downloadBytesPerSec),
                chip.peers,
            )
        }
        transportCoverage?.visibility = if (coverage == null) View.GONE else View.VISIBLE

        val ahead = if (coverage == null || scrubbing) null else coverage.aheadMs(film, chip.bufferAheadMs)
        transportProgress?.secondaryProgress = if (ahead == null) 0 else {
            PlaybackTransport.progressPermille(film.positionMs + ahead, film.durationMs)
        }
        if (coverage == null) return
        val target = when {
            torrentSession?.onRemovableStorage == true -> R.string.playback_transport_usb
            torrentSession?.keepWholeFile == true -> R.string.playback_transport_tv
            else -> R.string.playback_transport_cache
        }
        val downloaded = getString(target, percentFormat.format(coverage.permille / 1000.0))
        val reserve = when {
            scrubbing -> null
            coverage.toEnd -> getString(R.string.playback_transport_to_end)
            ahead == null -> null
            ahead < 60_000L -> getString(R.string.playback_transport_seconds, ahead / 1000L)
            else -> getString(R.string.playback_transport_minutes, ahead / 60_000L, ahead / 1000L % 60)
        }
        transportCoverage?.text = if (reserve == null) downloaded else "$downloaded    ·    $reserve"
    }

    fun currentPositionMs(): Long = playbackPositionMs() ?: 0L

    fun playbackPositionMs(): Long? = player?.let { filmClockNow(it).positionMs }

    private fun notePlayerError(error: PlaybackException) {
        diagnostic { android.util.Log.e(TAG, "Player error: ${error.errorCodeName}") }
        (activity as? PlaybackActivity)?.notePlaybackFailure()
    }

    fun durationMs(): Long = player?.let { filmClockNow(it).durationMs }?.takeIf { it > 0L } ?: 0L

    private fun filmClockNow(exo: ExoPlayer): PlaybackTransport.FilmClock =
        filmClockAt(exo, exo.currentPosition)

    private fun filmClockAt(exo: ExoPlayer, windowPositionMs: Long): PlaybackTransport.FilmClock {
        val sizes = torrentSession?.playChain?.map { it.size }.orEmpty()
        val windowDuration = exo.duration
        return PlaybackTransport.filmClock(
            fileSizes = sizes,
            windowIndex = exo.currentMediaItemIndex,
            windowPositionMs = windowPositionMs,
            windowDurationMs = if (windowDuration > 0L) windowDuration else 0L,
        )
    }

    fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val picker = trackPicker
        val place = when {
            picker?.visible == true -> PlaybackRemote.Place.Picker
            stallPanel?.visibility == View.VISIBLE -> PlaybackRemote.Place.Stall
            errorOverlayVisible() -> PlaybackRemote.Place.Error
            player == null -> return false
            else -> PlaybackRemote.Place.Playing
        }
        val opensDetails = place == PlaybackRemote.Place.Playing && TransportOverlayFocus.okOpensDetails(
            detailsFocused = detailsButton?.hasFocus() == true,
            armedByDown = detailsFocusArmed,
            scrubbing = scrubPreview.active,
        )
        val exo = player
        return when (PlaybackRemote.decide(place, keyCode, opensDetails)) {
            PlaybackRemote.Action.Pass -> false
            PlaybackRemote.Action.Consume -> true
            PlaybackRemote.Action.ClosePicker -> {
                closeTrackPicker()
                true
            }
            PlaybackRemote.Action.PickerUp -> picker?.onKeyNavigate(true) ?: true
            PlaybackRemote.Action.PickerDown -> picker?.onKeyNavigate(false) ?: true
            PlaybackRemote.Action.ConfirmTrack -> picker?.onKeyOk() ?: true
            PlaybackRemote.Action.ActivateStall -> {
                when (view?.findFocus()) {
                    stallSecondary -> stallSecondary?.performClick()
                    else -> stallPrimary?.performClick()
                }
                true
            }
            PlaybackRemote.Action.TransportUp -> onTransportVertical(up = true)
            PlaybackRemote.Action.TransportDown -> onTransportVertical(up = false)
            PlaybackRemote.Action.OpenDetails -> {
                detailsButton?.performClick()
                true
            }
            PlaybackRemote.Action.TogglePlay -> {
                if (exo != null) playTransportKey(exo, SeekScrub.PlayKey.Ok)
                true
            }
            PlaybackRemote.Action.Play -> {
                if (exo != null) playTransportKey(exo, SeekScrub.PlayKey.Play)
                true
            }
            PlaybackRemote.Action.Pause -> {
                if (exo != null) playTransportKey(exo, SeekScrub.PlayKey.Pause)
                true
            }
            PlaybackRemote.Action.PlayPause -> {
                if (exo != null) playTransportKey(exo, SeekScrub.PlayKey.PlayPause)
                true
            }
            PlaybackRemote.Action.SeekForward -> {
                scrubBy(SeekScrub.Direction.Forward, event?.repeatCount ?: 0)
                true
            }
            PlaybackRemote.Action.SeekBack -> {
                scrubBy(SeekScrub.Direction.Back, event?.repeatCount ?: 0)
                true
            }
            PlaybackRemote.Action.OpenTracks -> {
                openTrackPicker()
                true
            }
        }
    }

    private fun errorOverlayVisible(): Boolean {
        val overlay = activity?.findViewById<View>(R.id.playback_overlay) ?: return false
        return overlay.visibility == View.VISIBLE
    }

    private fun scrubBy(direction: SeekScrub.Direction, repeatCount: Int) {
        val exo = player ?: return
        detailsFocusArmed = false
        val duration = exo.duration.takeIf { it > 0L } ?: 0L
        scrubPreview = SeekScrub.step(
            scrubPreview,
            direction,
            android.os.SystemClock.elapsedRealtime(),
            exo.currentPosition.coerceAtLeast(0L),
            duration,
            repeatCount,
        )
        transportEngaged = true
        bannerHandler.removeCallbacks(scrubCommit)
        bannerHandler.postDelayed(scrubCommit, SeekScrub.COMMIT_QUIET_MS)
        renderTransport()
        focusTimeline()
    }

    fun detailsConfirmUpBelongsToTimeline(): Boolean {
        if (detailsButton?.hasFocus() != true) return false
        return !TransportOverlayFocus.okOpensDetails(
            detailsFocused = true,
            armedByDown = detailsFocusArmed,
            scrubbing = scrubPreview.active,
        )
    }

    private fun playTransportKey(exo: ExoPlayer, key: SeekScrub.PlayKey) {
        if (!TransportOverlayFocus.mediaKeyOpensDetails() &&
            !TransportOverlayFocus.keepDetailsFocus(detailsFocusArmed, scrubPreview.active) &&
            (scrubPreview.active || detailsButton?.hasFocus() == true)
        ) {
            focusTimeline()
        }
        onTransportKey(exo, key)
    }

    private fun onTransportKey(exo: ExoPlayer, key: SeekScrub.PlayKey) {
        when (SeekScrub.onPlayKey(transportPhase(), key)) {
            SeekScrub.PlayResult.CommitAndPlay -> commitScrub(playAfter = true, fromQuietPeriod = false)
            SeekScrub.PlayResult.StayAtTarget -> {
                userRequestedPause = false
                exo.playWhenReady = true
                startBufferSatisfied = true
                noteTransportResume()
                updateBufferingOverlay()
                renderTransport()
            }
            SeekScrub.PlayResult.Pause -> {
                userRequestedPause = true
                exo.playWhenReady = false
                noteTransportPause()
                renderTransport()
            }
            SeekScrub.PlayResult.Play -> {
                userRequestedPause = false
                exo.playWhenReady = true
                startBufferSatisfied = true
                noteTransportResume()
                renderTransport()
            }
            SeekScrub.PlayResult.TogglePause -> {
                userRequestedPause = exo.playWhenReady
                exo.playWhenReady = !exo.playWhenReady
                if (exo.playWhenReady) {
                    startBufferSatisfied = true
                    noteTransportResume()
                } else {
                    noteTransportPause()
                }
                renderTransport()
            }
        }
    }

    private fun transportPhase(): SeekScrub.Phase {
        if (scrubPreview.active) return SeekScrub.Phase.Scrubbing
        val exo = player ?: return SeekScrub.Phase.Idle
        return when (exo.playbackState) {
            Player.STATE_BUFFERING -> SeekScrub.Phase.Buffering
            Player.STATE_IDLE -> SeekScrub.Phase.Idle
            Player.STATE_ENDED -> SeekScrub.Phase.Ended
            else -> SeekScrub.Phase.Ready
        }
    }

    private fun commitScrub(playAfter: Boolean, fromQuietPeriod: Boolean) {
        val preview = scrubPreview
        if (!preview.active) return
        if (fromQuietPeriod && !SeekScrub.shouldCommit(preview, android.os.SystemClock.elapsedRealtime())) return
        val target = preview.targetMs
        scrubPreview = SeekScrub.Preview.idle()
        bannerHandler.removeCallbacks(scrubCommit)
        val exo = player ?: return
        (activity as? PlaybackActivity)?.noteUserSeek(target)
        val duration = preview.durationMs.takeIf { it > 0L } ?: exo.duration.takeIf { it > 0L } ?: 0L

        if (target !in exo.currentPosition..exo.bufferedPosition) coordinator?.onUserSeek(target, duration)
        val clamped = if (duration > 0L) target.coerceAtMost(duration) else target.coerceAtLeast(0L)
        exo.seekTo(exo.currentMediaItemIndex, clamped)
        if (playAfter) {
            userRequestedPause = false
            exo.playWhenReady = true
            startBufferSatisfied = true
            noteTransportResume()
        }
        updateBufferingOverlay()
        renderTransport()
        focusTimeline()
    }

    private fun closeTrackPicker() {
        trackPicker?.visible = false
        renderTransport()
        if (transportRoot?.visibility == View.VISIBLE) focusTimeline()
    }

    private fun openTrackPicker() {
        val tracks = lastTracks ?: return
        refreshPicker(tracks)
        val picker = trackPicker ?: return
        picker.focusAudio(Media3TracksMapper.selectedAudioStableId(tracks))
        picker.visible = true
        renderTransport()
    }

    private fun onTransportVertical(up: Boolean): Boolean {
        when (
            TransportOverlayFocus.onVertical(
                up = up,
                detailsFocused = detailsButton?.hasFocus() == true,
                transportVisible = transportRoot?.visibility == View.VISIBLE,
                scrubbing = scrubPreview.active,
            )
        ) {
            TransportOverlayFocus.Vertical.ToTimeline -> focusTimeline()
            TransportOverlayFocus.Vertical.ToDetails -> armDetailsFocus()
            TransportOverlayFocus.Vertical.ToTracks -> openTrackPicker()
        }
        return true
    }

    private fun focusTimeline() {
        val token = ++timelineFocusToken
        detailsFocusArmed = false
        fun move() {
            if (token != timelineFocusToken || !isAdded) return
            if (transportRoot?.visibility != View.VISIBLE) return
            timelineFocusTarget()?.requestFocus()
        }
        move()
        transportRoot?.post { move() }
    }

    private fun timelineFocusTarget(): View? {
        val bar = transportProgress
        if (bar != null && bar.visibility == View.VISIBLE) return bar
        val clock = transportClock
        if (clock != null && clock.visibility == View.VISIBLE) return clock
        return null
    }

    private fun armDetailsFocus() {
        val button = detailsButton ?: return
        timelineFocusToken++
        detailsFocusArmed = true
        if (button.requestFocus()) return
        button.post {
            if (detailsFocusArmed && !scrubPreview.active) button.requestFocus()
        }
    }

    private fun queuedMs(chip: PlaybackChipState): Long =
        player?.let { (it.bufferedPosition - it.currentPosition).coerceAtLeast(0L) } ?: chip.bufferAheadMs

    private fun renderStartupBuffer(chip: PlaybackChipState) {
        if (!isAdded || startBufferSatisfied) return
        val text = if (chip.label == TorrentPlaybackLabel.Completed) labelText(chip.label)
            else labelText(chip.label) + "  ·  " + bufferDetail(chip)
        if (statusChip?.text != text) statusChip?.text = text
        val target = PlaybackTuning.START_BUFFER_SECONDS * 1000
        bufferBar?.max = target
        bufferBar?.progress = queuedMs(chip).coerceAtMost(target.toLong()).toInt()
    }

    private fun bufferDetail(chip: PlaybackChipState): String {
        val target = PlaybackTuning.START_BUFFER_SECONDS
        val queued = (queuedMs(chip) / 1000L).coerceIn(0L, target.toLong())
        val source = when {
            chip.label == TorrentPlaybackLabel.Completed -> getString(R.string.playback_state_completed)
            chip.peers == 0 -> getString(R.string.playback_looking_for_peers)
            else -> getString(R.string.playback_wait_rate, chip.downloadBytesPerSec / (1024.0 * 1024.0), chip.peers)
        }
        return getString(R.string.playback_buffer_detail, source, queued, target)
    }

    private fun updateBufferingOverlay() {
        if (!isAdded) return
        val overlay = bufferingOverlay ?: return
        val exo = player
        val backdropUp = loadingBackdrop?.visibility == View.VISIBLE
        if (startBufferSatisfied) {
            reserveStartedMs = 0L
            reserveWaitSeconds = 0L
        }
        val waiting = exo != null && !backdropUp && (
            (reserveWaitSeconds > 0 && !userRequestedPause) ||
            exo.playbackState == Player.STATE_BUFFERING ||
                (lastChip?.label == TorrentPlaybackLabel.Buffering && !exo.isPlaying && !userRequestedPause)
            )
        overlay.visibility = if (waiting) View.VISIBLE else View.GONE
        if (!waiting) return
        val chip = lastChip
        bufferingDetail?.text = if (reserveWaitSeconds > 0) {
            getString(R.string.playback_disk_wait, reserveWaitSeconds)
        } else chip?.let(::bufferDetail).orEmpty()
    }

    override fun onStop() {
        player?.pause()
        super.onStop()
    }

    fun retryInPlace(checkpoint: Long): Boolean {
        val exo = player ?: return false
        if (exo.playerError == null || codecBlocked || exo.mediaItemCount == 0) return false
        if (!localFilePlayback && torrentSession?.handle?.isValid != true) return false
        val pos = if (exo.mediaItemCount == 1) maxOf(checkpoint, exo.currentPosition) else exo.currentPosition
        currentAudioId?.let { userOverride = UserTrackOverride(it, currentTextId, subtitlesOff) }
        tracksApplied = false
        restoringAudio = false
        startBufferSatisfied = false
        exo.playWhenReady = false
        exo.seekTo(exo.currentMediaItemIndex, pos.coerceAtLeast(0L))
        exo.prepare()
        diagnostic { android.util.Log.i(TAG, "retry in place positionMs=$pos track=$currentAudioId") }
        return true
    }

    fun releasePlayer(final: Boolean = true) {
        if (final) bannerHandler.removeCallbacksAndMessages(null)
        chipJob?.cancel()
        lastChip = null
        lastTracks = null
        audioHintText = null
        audioHintUntil = 0L
        pendingManualAudio = null
        audioHint?.visibility = View.GONE
        trackPicker?.visible = false
        val old = player
        player = null
        playerView?.player = null
        old?.release()
        coordinator?.cancel()
    }

    override fun onDestroyView() {
        releasePlayer()
        super.onDestroyView()
    }

    companion object {
        private const val ARG_TITLE = "title"
        private const val ARG_POSTER = "poster"
        private const val TAG = "PlaybackVideoFragment"

        fun newInstance(title: String, posterUrl: String?): PlaybackVideoFragment =
            PlaybackVideoFragment().apply {
                arguments = bundleOf(ARG_TITLE to title, ARG_POSTER to posterUrl)
            }
    }
}
