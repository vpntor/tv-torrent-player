package org.tvtorrentplayer.tv.ui.playback

import org.tvtorrentplayer.tv.diagnostic
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.commit
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.tvtorrentplayer.tv.MainActivity
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.ui.UiLocale
import org.tvtorrentplayer.tv.ui.details.AudioOption
import org.tvtorrentplayer.tv.ui.details.TitleAudioKeys
import org.tvtorrentplayer.tv.ui.details.TitleAudioPlayback
import org.tvtorrentplayer.tv.playback.FindAnotherReleaseNavigator
import org.tvtorrentplayer.tv.playback.LocalStreamServer
import org.tvtorrentplayer.tv.playback.PlaybackByteOffset
import org.tvtorrentplayer.tv.playback.tracks.ReleaseListCodecSplit
import org.tvtorrentplayer.tv.playback.PlaybackRemote
import org.tvtorrentplayer.tv.playback.PlaybackDetailsReturn
import org.tvtorrentplayer.tv.playback.PlaybackCheckpoint
import org.tvtorrentplayer.tv.playback.PlaybackChain
import org.tvtorrentplayer.tv.playback.PlaybackExitSnapshot
import org.tvtorrentplayer.tv.playback.PlaybackPanel
import org.tvtorrentplayer.tv.playback.PlaybackSessionStore
import org.tvtorrentplayer.tv.playback.PlaybackTuning
import org.tvtorrentplayer.tv.playback.StorageGuard
import org.tvtorrentplayer.tv.playback.MissingTorrentMetadata
import org.tvtorrentplayer.tv.playback.UsbPlaybackFailure
import org.tvtorrentplayer.tv.playback.TorrentEngine
import org.tvtorrentplayer.tv.playback.TorrentPlaybackCoordinator
import org.tvtorrentplayer.tv.download.LocalPlaybackPick
import org.tvtorrentplayer.tv.download.PlaybackDownload
import org.tvtorrentplayer.tv.playback.TorrentPlaySession
import org.tvtorrentplayer.tv.series.EpisodeWatchProgress
import org.tvtorrentplayer.tv.series.InfoHashHex
import org.tvtorrentplayer.tv.search.ReleaseMember
import org.tvtorrentplayer.tv.ui.error.ErrorStateFragment

class PlaybackActivity : FragmentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(UiLocale.wrap(newBase))
    }

    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var engine: TorrentEngine
    @Volatile private var teardownStarted = false
    private var streamServer: LocalStreamServer? = null
    private var session: TorrentPlaySession? = null
    private var coordinator: TorrentPlaybackCoordinator? = null
    private var playFragment: PlaybackVideoFragment? = null

    private var members: List<ReleaseMember> = emptyList()
    private var selectedIndex: Int = 0
    private var magnetUri: String = ""
    private var torrentBase64: String? = null
    private var releaseUrl: String = ""
    private var displayTitle: String = ""
    private var posterUrl: String? = null
    private var resumePositionMs: Long = 0L
    private var resumePlaybackByte: Long = 0L
    private var fileIndex: Int = -1
    private var cwCleanTitle: String? = null
    private var cwYear: Int? = null
    private var cwMemberJson: String? = null
    private var lastPositionMs: Long = 0L
    private var lastCheckpointAtMs: Long = 0L
    private var keptDurationMs: Long? = null
    private var holdBackward: Boolean = false
    private var newPlayerSeen: Boolean = false
    private var restartedFromStart: Boolean = false
    private var restartSeekLanded: Boolean = false
    private var transportPreview: Boolean = false
    private var findAnotherNavigator: FindAnotherReleaseNavigator? = null
    private var measurePlaybackJob: Job? = null
    private var checkpointJob: Job? = null
    private var openingJob: Job? = null
    private var keptDownloadHash: String? = null
    private var keptDownloadFileIndex: Int = -1
    private var keptDownloadPlayByte: Long = -1L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_playback)
        TvApplication.from(this).playbackInProgress.set(true)
        readIntent()
        findAnotherNavigator = FindAnotherReleaseNavigator(this)
        engine = TorrentEngine(this)
        if (savedInstanceState == null) {
            playFragment = PlaybackVideoFragment.newInstance(displayTitle, posterUrl)
            supportFragmentManager.commit {
                replace(R.id.playback_container, playFragment!!)
            }
        } else {
            playFragment = supportFragmentManager.findFragmentById(R.id.playback_container) as? PlaybackVideoFragment
        }
        transportPreview = org.tvtorrentplayer.tv.BuildConfig.DEBUG &&
            intent.getStringExtra(EXTRA_TRANSPORT_PREVIEW) == "1"
        maybeLogMeasurePlayback()
        if (!transportPreview) startCheckpointLoop()
        supportFragmentManager.setFragmentResultListener(ErrorStateFragment.REQUEST_KEY, this) { _, bundle ->
            if (!bundle.getBoolean(ErrorStateFragment.RESULT_ACTION)) return@setFragmentResultListener
            val retry = bundle.getBoolean(ErrorStateFragment.RESULT_PRIMARY_RETRIES, true)
            if (retry) {
                lifecycleScope.launch { retryTorrentSession() }
            } else {
                finish()
            }
        }
        if (transportPreview) {
            window.decorView.post {
                if (isDestroyed) return@post
                supportFragmentManager.executePendingTransactions()
                playFragment?.showTransportPreview()
            }
            return
        }
        val debugLocalFile = if (org.tvtorrentplayer.tv.BuildConfig.DEBUG ||
            org.tvtorrentplayer.tv.BuildConfig.BUILD_TYPE == "updateQa") {
            intent.getStringExtra("debug_local_file")?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        if (debugLocalFile != null) {
            val languages = intent.getStringExtra(EXTRA_AUDIO_LANGUAGE).orEmpty()
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            val kind = intent.getStringExtra(EXTRA_AUDIO_KIND)
            window.decorView.post {
                if (isDestroyed) return@post
                supportFragmentManager.executePendingTransactions()
                playFragment?.startLocalFile(File(debugLocalFile), 0L, languages, kind)
            }
            return
        }
        lifecycleScope.launch {
            try {
                startTorrentSession()
            } catch (e: Exception) {
                handleSessionFailure(e)
            }
        }
    }

    fun onRestartFromBeginning() {
        restartedFromStart = true
        restartSeekLanded = false
        holdBackward = false
        newPlayerSeen = false
        resumePositionMs = 0L
        resumePlaybackByte = 0L
        lastPositionMs = 0L
        session?.let { engine.restartAtStart(it) }
        writeRestartCheckpoint()
        playFragment?.seekToStart()
        diagnostic { Log.i(TAG, "restart from the beginning") }
    }

    fun returnToTitleDetails() {
        val url = releaseUrl.ifBlank { members.getOrNull(selectedIndex)?.url.orEmpty() }
        val main = TvApplication.from(this).activityTracker.currentMainActivity()
            ?.takeIf { !it.isFinishing && !it.isDestroyed }
        val list = members.ifEmpty { resolveMemberForExit()?.let { listOf(it) }.orEmpty() }
        when (
            PlaybackDetailsReturn.step(
                sameTitleAlreadyShowing = main?.showingDetailsFor(url) == true,
                canOpenTitle = list.isNotEmpty(),
            )
        ) {
            PlaybackDetailsReturn.Step.Finish,
            PlaybackDetailsReturn.Step.FinishWithoutDetails,
            -> finish()
            PlaybackDetailsReturn.Step.OpenTitle -> {
                val membersJson = json.encodeToString(ListSerializer(ReleaseMember.serializer()), list)
                val index = selectedIndex.coerceIn(0, list.lastIndex)
                val poster = posterUrl?.takeIf { it.isNotBlank() }
                    ?: list.getOrNull(index)?.record?.posterUrl?.takeIf { it.isNotBlank() }
                val year = cwYear ?: list.getOrNull(index)?.record?.year
                val home = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(EXTRA_OPEN_DETAILS_MEMBERS, membersJson)
                    putExtra(EXTRA_OPEN_DETAILS_INDEX, index)
                    poster?.let { putExtra(EXTRA_OPEN_DETAILS_POSTER, it) }
                    displayTitle.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_OPEN_DETAILS_TITLE, it) }
                    year?.let { putExtra(EXTRA_OPEN_DETAILS_YEAR, it) }
                }
                startActivity(home)
                finish()
            }
        }
    }

    private fun maybeLogMeasurePlayback() {
        if (!org.tvtorrentplayer.tv.BuildConfig.DEBUG &&
            intent.getStringExtra("measure_playback") != "1"
        ) {
            return
        }
        measurePlaybackJob = lifecycleScope.launch {
            while (isActive) {
                val positionMs = playFragment?.currentPositionMs()
                if (positionMs != null) {
                    val playbackByte = session?.playbackByte ?: 0L
                    diagnostic { Log.i("MeasurePlayback", "positionMs=$positionMs playbackByte=$playbackByte") }
                }
                delay(1000)
            }
        }
    }

    private fun readIntent() {
        members = json.decodeFromString(
            ListSerializer(ReleaseMember.serializer()),
            intent.getStringExtra(EXTRA_MEMBERS_JSON).orEmpty().ifBlank { "[]" },
        )
        selectedIndex = intent.getIntExtra(EXTRA_SELECTED_INDEX, 0)
        magnetUri = intent.getStringExtra(EXTRA_MAGNET).orEmpty()
        torrentBase64 = intent.getStringExtra(EXTRA_TORRENT_BASE64)
        releaseUrl = intent.getStringExtra(EXTRA_RELEASE_URL).orEmpty()
        displayTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        posterUrl = intent.getStringExtra(EXTRA_POSTER)
        resumePositionMs = intent.getLongExtra(EXTRA_RESUME_POSITION_MS, 0L).coerceAtLeast(0L)
        resumePlaybackByte = intent.getLongExtra(EXTRA_RESUME_PLAYBACK_BYTE, 0L).coerceAtLeast(0L)
        fileIndex = intent.getIntExtra(EXTRA_FILE_INDEX, -1)
        cwCleanTitle = intent.getStringExtra(EXTRA_CW_CLEAN_TITLE)
        if (intent.hasExtra(EXTRA_CW_YEAR)) {
            cwYear = intent.getIntExtra(EXTRA_CW_YEAR, 0)
        }
        cwMemberJson = intent.getStringExtra(EXTRA_CW_MEMBER_JSON)
    }

    private suspend fun retryTorrentSession() {
        capturePosition(acceptRewind = false, force = true)
        val checkpoint = if (lastPositionMs > 0L) lastPositionMs else storedCheckpointMs()
        resumePositionMs = PlaybackCheckpoint.retrySeekMs(resumePositionMs, checkpoint)
        holdBackward = resumePositionMs > 0L
        newPlayerSeen = false
        diagnostic { Log.i(TAG, "retry seeks to positionMs=$resumePositionMs") }
        dismissPlaybackError()
        if (playFragment?.retryInPlace(resumePositionMs) == true) return
        resumePlaybackByte = session?.mediaReadByte?.takeIf { it > 0L } ?: resumePlaybackByte
        playFragment?.releasePlayer(final = false)
        teardown(deleteData = false)
        teardownStarted = false
        engine = TorrentEngine(this)
        try {
            startTorrentSession()
        } catch (e: Exception) {
            handleSessionFailure(e)
        }
    }

    fun notePlaybackFailure() {
        capturePosition(acceptRewind = false, force = true)
    }

    fun noteUserSeek(positionMs: Long) {
        val target = positionMs.coerceAtLeast(0L)
        if (target > PlaybackCheckpoint.RESTART_LANDED_MS) {
            restartedFromStart = false
            restartSeekLanded = false
        }
        holdBackward = false
        newPlayerSeen = true
        lastPositionMs = target
        resumePositionMs = target
        if (target > 0L) {
            writeEpisodeCheckpoint(target)
        } else {
            writeRestartCheckpoint()
        }
        diagnostic { Log.i(TAG, "user seek target positionMs=$target") }
    }

    fun onReplacementPlayer() {
        if (holdBackward) newPlayerSeen = true
    }

    private fun startCheckpointLoop() {
        checkpointJob?.cancel()
        checkpointJob = lifecycleScope.launch {
            while (isActive) {
                delay(PlaybackCheckpoint.INTERVAL_MS)
                capturePosition(acceptRewind = true, force = false)
            }
        }
    }

    private fun capturePosition(acceptRewind: Boolean, force: Boolean) {
        if (restartedFromStart) {
            val live = playFragment?.playbackPositionMs()
            if (!restartSeekLanded && live != null && live <= PlaybackCheckpoint.RESTART_LANDED_MS) {
                restartSeekLanded = true
            }
            if (PlaybackCheckpoint.stillAtRestart(restartSeekLanded, live)) {
                lastPositionMs = 0L
                resumePositionMs = 0L
                resumePlaybackByte = 0L
                holdBackward = false
                if (force) writeRestartCheckpoint()
                return
            }
            restartedFromStart = false
            restartSeekLanded = false
        }
        val live = playFragment?.playbackPositionMs()
        if (holdBackward && !newPlayerSeen) {
            if (force && lastPositionMs > 0L) writeEpisodeCheckpoint(lastPositionMs)
            return
        }
        if (holdBackward && (live == null || live + EpisodeWatchProgress.WATCHED_REMAINING_MS < resumePositionMs)) {
            if (force && lastPositionMs > 0L) writeEpisodeCheckpoint(lastPositionMs)
            return
        }
        if (holdBackward) {
            holdBackward = false
            newPlayerSeen = false
        }
        val allowRewind = acceptRewind && !(live == 0L && lastPositionMs > 0L)
        val position = if (live == null) {
            lastPositionMs
        } else {
            PlaybackCheckpoint.positionToKeep(lastPositionMs, live, allowRewind)
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && !PlaybackCheckpoint.due(now, lastCheckpointAtMs, position)) return
        if (position <= 0L && !acceptRewind) return
        if (position <= 0L && lastPositionMs <= 0L) return
        lastPositionMs = position
        if (position > 0L) resumePositionMs = position
        val readByte = session?.mediaReadByte ?: 0L
        if (readByte > resumePlaybackByte) resumePlaybackByte = readByte
        val incomingDuration = playFragment?.durationMs()?.takeIf { it > 0L }
        keptDurationMs = PlaybackCheckpoint.durationToKeep(keptDurationMs, incomingDuration)
        lastCheckpointAtMs = now
        writeEpisodeCheckpoint(position)
    }

    private fun writeRestartCheckpoint() {
        val playedIndex = currentFileIndex()
        val hash = currentInfoHash() ?: return
        if (playedIndex < 0) return
        val url = releaseUrl.ifBlank { members.getOrNull(selectedIndex)?.url.orEmpty() }
        TvApplication.from(this).episodeProgress.restart(hash, playedIndex, url)
    }

    private fun writeEpisodeCheckpoint(position: Long) {
        val playedIndex = currentFileIndex()
        val hash = currentInfoHash() ?: return
        if (playedIndex < 0) return
        val app = TvApplication.from(this)
        val previous = app.episodeProgress.point(hash, playedIndex)
        val duration = PlaybackCheckpoint.durationToKeep(previous?.durationMs, keptDurationMs)
        keptDurationMs = duration
        val url = releaseUrl.ifBlank { members.getOrNull(selectedIndex)?.url.orEmpty() }
        app.episodeProgress.remember(
            infoHash = hash,
            fileIndex = playedIndex,
            positionMs = position,
            durationMs = duration,
            releaseUrl = url,
            playbackByte = (session?.mediaReadByte ?: 0L).takeIf { it > 0L } ?: previous?.playbackByte,
            fileSizeBytes = session?.playbackLength()?.takeIf { it > 0L } ?: previous?.fileSizeBytes,
        )
    }

    private fun storedCheckpointMs(): Long {
        val hash = currentInfoHash() ?: return 0L
        val index = currentFileIndex()
        if (index < 0) return 0L
        return TvApplication.from(this).episodeProgress.point(hash, index)?.positionMs ?: 0L
    }

    private fun currentFileIndex(): Int = when {
        fileIndex >= 0 -> fileIndex
        session?.selectedFile != null -> session?.selectedFile?.index ?: -1
        else -> -1
    }

    private fun currentInfoHash(): String? =
        InfoHashHex.fromMagnet(magnetUri)
            ?: session?.torrentInfo?.infoHashV1()?.toString()?.lowercase()

    private fun handleSessionFailure(e: Exception) {
        teardown(deleteData = true)
        when {
            e is TimeoutCancellationException -> showFatal(R.string.playback_no_peers_title, false)
            e is IllegalStateException && e.message?.contains("No playable video", ignoreCase = true) == true ->
                showFatal(R.string.error_no_playable_video, false)
            e is MissingTorrentMetadata -> showFatal(R.string.playback_metadata_missing, true)
            e is UsbPlaybackFailure.Unavailable -> showFatal(R.string.storage_missing, false)
            e is UsbPlaybackFailure.InsufficientSpace -> showFatal(R.string.storage_usb_space, false)
            e is UsbPlaybackFailure.UnsupportedLayout -> showFatal(R.string.storage_large, false)
            e is IOException && isStorageFailure(e) -> showFatal(R.string.error_not_enough_storage, false)
            else -> showFatal(R.string.error_playback_generic, true)
        }
    }

    private fun isStorageFailure(e: IOException): Boolean {
        val msg = (e.message ?: "").lowercase()
        return msg.contains("no space") || msg.contains("enospc") || msg.contains("not enough")
    }

    private suspend fun startTorrentSession() {
        TvApplication.from(this).awaitPlaybackCleanup()
        val member = members.getOrNull(selectedIndex) ?: run {
            showFatal(R.string.error_release_not_available, false)
            return
        }
        if (magnetUri.isBlank()) {
            showFatal(R.string.error_playback_generic, true)
            return
        }
        val infoHash = InfoHashHex.fromMagnet(magnetUri)
        val app = TvApplication.from(this)
        val settingsLanguages = withTimeoutOrNull(2_000) {
            app.settingsRepository.settings.first().audioLanguageCodes
        } ?: listOf("en", "ru")
        val oneShotLanguage = intent.getStringExtra(EXTRA_AUDIO_LANGUAGE).orEmpty()
        val oneShotKind = intent.getStringExtra(EXTRA_AUDIO_KIND)
        val oneShot = if (oneShotLanguage.isBlank() && oneShotKind.isNullOrBlank()) {
            null
        } else {
            AudioOption(oneShotLanguage, oneShotKind?.takeIf { it.isNotBlank() })
        }
        val episode = fileIndex >= 0
        val remembered = if (episode) {
            app.titleAudioMemory.load(
                TitleAudioKeys.of(member.filmKey, infoHash = null, releaseUrl = member.url.ifBlank { releaseUrl }),
            )
        } else {
            null
        }
        val audioChoice = TitleAudioPlayback.pick(oneShot, remembered, episode)
        val preferred = TitleAudioPlayback.languages(settingsLanguages, audioChoice?.language)
        val preferredType = audioChoice?.kind?.takeIf { audioChoice.language.isNotBlank() }
        val releaseKey = member.url.ifBlank { releaseUrl }
        val trackOverride = if (oneShot != null) {
            null
        } else {
            withTimeoutOrNull(2_000) {
                app.trackPreferenceStore.load(releaseKey)
            }
        }

        val savedHash = infoHash?.takeIf { app.localLibrary.forPlayback(it, fileIndex) != null }
        if (savedHash != null) {
            openingJob = lifecycleScope.launch {
                delay(850)
                if (!isFinishing && !teardownStarted) playFragment?.showStallPanel(
                    getString(R.string.playback_open_download), getString(R.string.playback_verify_local),
                    getString(R.string.playback_action_wait), null, "opening",
                )
            }
        }
        val saved = if (savedHash == null) {
            null
        } else {
            withContext(Dispatchers.IO) { app.localLibrary.playableLocal(savedHash, fileIndex) }
        }
        val chosen = LocalPlaybackPick.choose(
            localPath = saved?.file?.absolutePath,
            complete = saved != null,
            streamUrl = "stream",
        )
        if (saved != null && chosen == saved.file.absolutePath) {
            openingJob?.cancel()
            playFragment?.hideStallPanel()
            fileIndex = saved.index
            val file = saved.file
            val resume = resumePositionMs
            diagnostic { Log.i(TAG, "play local file index=$fileIndex") }

            window.decorView.post {
                if (isDestroyed) return@post
                supportFragmentManager.executePendingTransactions()
                val fragment = playFragment
                if (fragment == null || !fragment.isAdded) {
                    diagnostic { Log.w(TAG, "local file player not ready") }
                    showFatal(R.string.error_playback_generic, true)
                    return@post
                }
                fragment.startLocalFile(file, resume, preferred, preferredType, releaseKey, trackOverride)
            }
            return
        }
        val handoff = if (savedHash == null) {
            null
        } else {
            withContext(Dispatchers.IO) { app.localLibrary.playbackHandoff(savedHash, fileIndex) { teardownStarted } }
        }
        if (teardownStarted) return
        if (handoff != null && infoHash != null) {
            keptDownloadHash = infoHash
            keptDownloadFileIndex = handoff.index
            diagnostic { Log.i(TAG, "using live download index=${handoff.index} partial=${handoff.partial}") }
        }
        val prefetchAhead = if (handoff?.partial == true) {
            PlaybackDownload.aheadBytes(handoff.storeBytes)
        } else {
            0L
        }
        val torrentSession = withContext(Dispatchers.IO) {
            engine.addMagnet(
                magnetUri,
                torrentBase64,
                handoff?.index ?: fileIndex,
                existingHandle = handoff?.handle,
                existingInfo = handoff?.original,
                existingPartBytes = handoff?.partBytes ?: 0L,
                saveDirectory = handoff?.saveDir,
                userDownload = handoff != null,
                prefetchAheadBytes = prefetchAhead,
                startByte = { size, count ->
                    PlaybackByteOffset.resumeWindowByte(
                        PlaybackChain.resumePositionMs(count, resumePositionMs), size, member, resumePlaybackByte,
                    )
                },
            )
        }
        session = torrentSession
        val playerResume = PlaybackChain.resumePositionMs(torrentSession.playChain.size, resumePositionMs)
        val playByte = torrentSession.playbackByte
        diagnostic { Log.i(TAG, "resume window byte=$playByte positionMs=$playerResume chain=${torrentSession.playChain.size}") }
        val server = LocalStreamServer(torrentSession)
        streamServer = server
        val url = withContext(Dispatchers.IO) { server.start() }
        diagnostic { Log.i(TAG, "Stream ready, fragment=${playFragment != null}") }
        openingJob?.cancel()
        playFragment?.hideStallPanel()
        coordinator = TorrentPlaybackCoordinator(
            scope = lifecycleScope,
            session = torrentSession,
            member = member,
            engine = engine,
            onPanel = { panel -> runOnUiThread { applyPanel(panel) } },
        )
        diagnostic { Log.i(TAG, "measuring speed before prepare byte=$playByte") }
        coordinator!!.begin(playByte) {
            if (isFinishing || isDestroyed || session !== torrentSession) return@begin
            diagnostic { Log.i(TAG, "starting player langs=$preferred type=$preferredType override=${trackOverride != null}") }
            playFragment?.startPlayback(
                streamUrl = url,
                coord = coordinator!!,
                member = member,
                session = torrentSession,
                server = server,
                engine = engine,
                preferredLanguages = preferred,
                releaseKey = releaseKey,
                userOverride = trackOverride,
                resumePositionMs = playerResume,
                preferredAudioType = preferredType,
            )
        }
    }

    private fun applyPanel(panel: PlaybackPanel) {
        if (teardownStarted) return
        when (panel) {
            PlaybackPanel.None -> playFragment?.hideStallPanel()
            is PlaybackPanel.WaitForPlayback -> playFragment?.showStallPanel(
                if (panel.phase == PlaybackPanel.WaitForPlayback.Phase.Checking)
                    getString(R.string.transfer_checking, panel.checkedPercent)
                else getString(R.string.playback_wait_title),
                waitDetail(panel),
                getString(R.string.playback_action_wait),
                getString(R.string.playback_find_another),
                panel.phase.name,
            )
            PlaybackPanel.SlowDownload -> playFragment?.showStallPanel(
                getString(R.string.playback_slow_title),
                null,
                getString(R.string.playback_action_wait),
                getString(R.string.playback_find_another),
                "slow",
            )
            PlaybackPanel.NoPeers -> playFragment?.showStallPanel(
                getString(R.string.playback_no_peers_title),
                null,
                getString(R.string.playback_action_wait),
                getString(R.string.playback_find_another),
                "no-peers",
            )
            is PlaybackPanel.Error -> {
                playFragment?.hideStallPanel()
                showFatal(panel.messageRes, panel.retries)
            }
        }
    }

    private fun waitDetail(panel: PlaybackPanel.WaitForPlayback): String {
        val mb = panel.rateBytesPerSec / (1024.0 * 1024.0)
        val rate = getString(R.string.playback_wait_rate, mb, panel.peers)
        val line = when (panel.phase) {
            PlaybackPanel.WaitForPlayback.Phase.Checking -> return getString(R.string.playback_verify_local)
            PlaybackPanel.WaitForPlayback.Phase.Connecting -> getString(R.string.playback_looking_for_peers)
            PlaybackPanel.WaitForPlayback.Phase.Measuring -> getString(R.string.playback_wait_measuring)
        }
        return "$rate\n$line"
    }

    fun onFindAnotherRelease() {
        teardown(deleteData = true)
        findAnotherNavigator?.onFindAnother(
            membersJson = intent.getStringExtra(EXTRA_MEMBERS_JSON),
            selectedIndex = selectedIndex,
            cleanTitle = cwCleanTitle ?: members.getOrNull(selectedIndex)?.record?.cleanTitle,
            displayTitle = displayTitle,
            year = cwYear ?: members.getOrNull(selectedIndex)?.record?.year,
            memberJson = cwMemberJson,
        )
    }

    fun showCodecError(codecName: String, rejectedVideo: Boolean) {
        val named = codecName.takeIf { it.isNotBlank() && it != "unknown" }

        val movie = intent.getIntExtra(EXTRA_FILE_INDEX, -1) < 0
        val member = members.getOrNull(selectedIndex)
        val store = TvApplication.from(this).codecCapabilitiesStore
        if (rejectedVideo && named != null && movie && member != null) {
            store.rememberVideoFailure(member, named)
        }
        teardown(deleteData = true)
        val message = when {
            named == null -> getString(R.string.error_unsupported_codec)
            rejectedVideo -> getString(R.string.error_video_format, named)
            else -> getString(R.string.error_unsupported_codec_named, named)
        }
        val alternatives = members.any {
            it.url != member?.url && store.unsupportedVideo(it) == null &&
                !ReleaseListCodecSplit.isUnsupported(it, store.getOrProbeBlocking().mimeTypes)
        }

        showFatalText(message, false, if (alternatives) R.string.playback_find_another else R.string.action_back)
    }

    private fun showFatalText(
        message: String,
        retries: Boolean,
        action: Int = if (retries) R.string.action_retry else R.string.action_back,
    ) {
        if (isFinishing || isDestroyed || supportFragmentManager.isDestroyed) return
        findViewById<android.view.View>(R.id.playback_overlay)?.visibility = android.view.View.VISIBLE
        supportFragmentManager.commit {
            replace(
                R.id.playback_overlay,
                ErrorStateFragment.newInstance(message, getString(action), retries),
                "playback_err",
            )
        }
    }

    fun showFatal(messageRes: Int, retries: Boolean) = showFatalText(getString(messageRes), retries)

    fun dismissPlaybackError() {
        findViewById<android.view.View>(R.id.playback_overlay)?.visibility = android.view.View.GONE
        supportFragmentManager.findFragmentByTag("playback_err")?.let { frag ->
            supportFragmentManager.commit { remove(frag) }
        }
    }

    override fun onPause() {
        capturePosition(acceptRewind = true, force = true)
        super.onPause()
    }

    override fun onDestroy() {
        measurePlaybackJob?.cancel()
        measurePlaybackJob = null
        checkpointJob?.cancel()
        checkpointJob = null
        capturePosition(acceptRewind = false, force = true)
        val position = lastPositionMs
        val dropByte = restartedFromStart && position <= 0L
        val app = TvApplication.from(this)
        val store: PlaybackSessionStore = app.playbackSessionStore

        val member = resolveMemberForExit()
        val url = releaseUrl.ifBlank { member?.url.orEmpty() }
        val readByte = session?.mediaReadByte ?: 0L
        val playbackByte = when {
            dropByte || position <= 0L -> null
            readByte > PlaybackTuning.STREAM_KEEP_BEHIND_BYTES -> readByte
            resumePlaybackByte > 0L -> resumePlaybackByte
            else -> null
        }
        val playerDuration = playFragment?.durationMs()?.takeIf { it > 0L }
        val duration = PlaybackCheckpoint.durationToKeep(keptDurationMs, playerDuration)
            ?: resolveMemberForExit()?.record?.durationMinutes?.takeIf { it > 0 }?.times(60_000L)
        diagnostic { Log.i(TAG, "saved playback byte=${playbackByte ?: 0L} positionMs=$position durationMs=${duration ?: 0L}") }
        playFragment?.releasePlayer()
        store.onPlaybackExited(
            PlaybackExitSnapshot(
                positionMs = position,
                magnetUri = magnetUri.takeIf { it.isNotBlank() },
                releaseUrl = url,
                durationMs = duration,
                displayTitle = displayTitle.ifBlank { member?.record?.cleanTitle ?: member?.titleRaw.orEmpty() },
                cleanTitle = member?.record?.cleanTitle ?: cwCleanTitle,
                year = member?.record?.year ?: cwYear,
                posterUrl = posterUrl ?: member?.record?.posterUrl,
                sizeBytes = member?.sizeBytes ?: member?.let { StorageGuard.estimateSizeBytes(it) },
                member = member,
                membersJson = intent.getStringExtra(EXTRA_MEMBERS_JSON),
                playbackByte = playbackByte,
                dropPlaybackByte = dropByte,
            ),
        )
        teardown(deleteData = true)
        TvApplication.from(this).playbackInProgress.set(false)
        super.onDestroy()
    }

    private fun resolveMemberForExit(): ReleaseMember? {
        members.getOrNull(selectedIndex)?.let { return it }
        val raw = cwMemberJson?.takeIf { it.isNotBlank() } ?: return null
        return try {
            json.decodeFromString(ReleaseMember.serializer(), raw)
        } catch (_: Exception) {
            null
        }
    }

    private fun teardown(deleteData: Boolean) {
        if (teardownStarted) return
        teardownStarted = true
        openingJob?.cancel()
        playFragment?.hideStallPanel()

        val hash = keptDownloadHash ?: currentInfoHash()
        val index = keptDownloadFileIndex
        val liveByte = session?.playbackByte?.takeIf { it > 0L }
        val playByte = liveByte ?: keptDownloadPlayByte.takeIf { it >= 0L } ?: resumePlaybackByte
        coordinator?.cancel()
        coordinator = null
        val previousServer = streamServer
        val previousEngine = engine
        streamServer = null
        session = null
        val borrowed = keptDownloadHash != null
        if (borrowed) keptDownloadPlayByte = playByte
        keptDownloadHash = null
        val app = TvApplication.from(this)
        val wipe = deleteData && PlaybackDownload.deleteDataOnExit(userDownload = borrowed)
        app.finishPlayback {
            try {
                previousServer?.stop()
            } finally {
                try { previousEngine.shutdown(wipe) }
                finally { if (hash != null) app.localLibrary.reattach(hash, index, playByte) }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (findViewById<android.view.View>(R.id.playback_overlay)?.isShown == true) {
            return super.dispatchKeyEvent(event)
        }
        val confirm = PlaybackRemote.isCenter(event.keyCode)
        if (confirm &&
            event.action == KeyEvent.ACTION_UP &&
            playFragment?.detailsConfirmUpBelongsToTimeline() == true
        ) {
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN &&
            playFragment?.onKeyDown(event.keyCode, event) == true
        ) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    companion object {
        const val EXTRA_MEMBERS_JSON = "members_json"
        const val EXTRA_SELECTED_INDEX = "selected_index"
        private const val TAG = "PlaybackActivity"
        const val EXTRA_MAGNET = "magnet"
        const val EXTRA_TORRENT_BASE64 = "torrent_base64"
        const val EXTRA_RELEASE_URL = "release_url"
        const val EXTRA_TITLE = "title"
        const val EXTRA_POSTER = "poster_url"
        const val EXTRA_OPEN_DETAILS_MEMBERS = "open_details_members"
        const val EXTRA_OPEN_DETAILS_INDEX = "open_details_index"
        const val EXTRA_OPEN_DETAILS_POSTER = "open_details_poster"
        const val EXTRA_OPEN_DETAILS_TITLE = "open_details_title"
        const val EXTRA_OPEN_DETAILS_YEAR = "open_details_year"
        const val EXTRA_TRANSPORT_PREVIEW = "dbg_transport_preview"
        const val EXTRA_RESUME_POSITION_MS = "resume_position_ms"
        const val EXTRA_RESUME_PLAYBACK_BYTE = "resume_playback_byte"
        const val EXTRA_FILE_INDEX = "file_index"
        const val EXTRA_AUDIO_LANGUAGE = "audio_language"
        const val EXTRA_AUDIO_KIND = "audio_kind"
        const val EXTRA_CW_CLEAN_TITLE = "cw_clean_title"
        const val EXTRA_CW_YEAR = "cw_year"
        const val EXTRA_CW_MEMBER_JSON = "cw_member_json"
    }
}
