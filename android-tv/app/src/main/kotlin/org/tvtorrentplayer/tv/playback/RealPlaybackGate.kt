package org.tvtorrentplayer.tv.playback

import org.tvtorrentplayer.tv.diagnostic
import android.content.Intent
import android.util.Log
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.tvtorrentplayer.tv.MainActivity
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.codec.CodecCapabilitiesStore
import org.tvtorrentplayer.tv.data.NodeRepository
import org.tvtorrentplayer.tv.data.continuewatching.ContinueWatchingEntry
import org.tvtorrentplayer.tv.data.continuewatching.ContinueWatchingRepository
import org.tvtorrentplayer.tv.download.DeviceVolumes
import org.tvtorrentplayer.tv.model.NodeStatus
import org.tvtorrentplayer.tv.network.ApiCallResult
import org.tvtorrentplayer.tv.network.NodeApi
import org.tvtorrentplayer.tv.search.ReleaseMember
import org.tvtorrentplayer.tv.ui.ActivityTracker
import org.tvtorrentplayer.tv.ui.error.ErrorStateFragment
import org.tvtorrentplayer.tv.ui.playback.PlaybackActivity

class RealPlaybackGate(
    private val application: TvApplication,
    private val nodeRepository: NodeRepository,
    private val nodeApi: NodeApi,
    private val codecStore: CodecCapabilitiesStore,
    private val activityTracker: ActivityTracker,
    private val sessionStore: PlaybackSessionStore,
    private val continueWatchingRepository: ContinueWatchingRepository,
) : PlaybackGate {

    private val json = Json { ignoreUnknownKeys = true }

    private var pendingMember: ReleaseMember? = null
    private var pendingMembers: List<ReleaseMember>? = null
    private var pendingIndex: Int = 0
    private var pendingCwEntry: ContinueWatchingEntry? = null
    private var pendingFileIndex: Int = -1
    private var pendingResumeMs: Long = 0L
    private var pendingResumeByte: Long = 0L
    private var queuedAudio: AudioPick? = null
    private var pendingAudio: AudioPick? = null
    private var armedFileIndex: Int = -1
    private var armedResumeMs: Long = 0L
    private var armedResumeByte: Long = 0L
    private var armedMagnet: String? = null
    private var openedKey: String? = null
    private var openedAtMs: Long = 0L
    private var authRetryUsed = false
    private val pendingPlay = PendingPlayGuard()
    private var playJob: Job? = null

    override fun playAudio(member: ReleaseMember, language: String, kind: String?) {
        queuedAudio = AudioPick(language.trim(), kind?.trim()?.ifEmpty { null })
        checkBeforePlay(member)
    }

    override fun playFile(member: ReleaseMember, fileIndex: Int, resumeMs: Long) {
        queuedAudio = null
        armedFileIndex = fileIndex
        armedResumeMs = resumeMs.coerceAtLeast(0L)
        armedResumeByte = 0L
        checkBeforePlay(member)
    }

    override fun playAt(
        member: ReleaseMember,
        fileIndex: Int,
        resumeMs: Long,
        resumeByte: Long,
        audioLanguage: String?,
        audioKind: String?,
        knownMagnet: String?,
        history: ContinueWatchingEntry?,
    ) {
        val language = audioLanguage?.trim().orEmpty()
        val kind = audioKind?.trim()?.ifEmpty { null }
        queuedAudio = if (language.isEmpty() && kind == null) null else AudioPick(language, kind)
        armedFileIndex = fileIndex
        armedResumeMs = resumeMs.coerceAtLeast(0L)
        armedResumeByte = if (armedResumeMs == 0L) 0L else resumeByte.coerceAtLeast(0L)
        val saved = history?.takeIf { it.release_url == member.url }
        armedMagnet = PlayLaunch.magnetToUse(knownMagnet, saved?.magnet_uri)
        checkBeforePlay(member, saved)
    }

    override fun checkBeforePlay(member: ReleaseMember) = checkBeforePlay(member, null)

    private fun checkBeforePlay(member: ReleaseMember, history: ContinueWatchingEntry?) {
        val audio = queuedAudio
        queuedAudio = null
        val fileIndex = armedFileIndex
        val resumeMs = armedResumeMs
        val resumeByte = armedResumeByte
        val passedMagnet = armedMagnet
        armedFileIndex = -1
        armedResumeMs = 0L
        armedResumeByte = 0L
        armedMagnet = null
        val knownMagnet = if (!passedMagnet.isNullOrBlank()) {
            PlayLaunch.magnetToUse(passedMagnet, stored = null)
        } else {
            PlayLaunch.magnetToUse(passed = null, stored = application.localLibrary.savedMagnet(member.url) ?: sessionStore.lastMagnet(member.url))
        }
        if (PlayLaunch.keepCurrentFetch(
                sameRelease = member.url.isNotBlank() && member.url == pendingMember?.url,
                sameFile = fileIndex == pendingFileIndex,
                fetchActive = playJob?.isActive == true,
                magnetReady = knownMagnet != null,
            )
        ) {
            diagnostic { Log.i(TAG, "play already in flight") }
            return
        }
        pendingFileIndex = fileIndex
        pendingResumeMs = resumeMs
        pendingResumeByte = resumeByte
        val main = activityTracker.currentMainActivity()
        if (application.playbackInProgress.get()) {
            dropPendingPlay()
            main?.let {
                showError(it, R.string.error_playback_busy, R.string.action_back, "err_busy", false)
            }
            return
        }
        if (main == null) {
            dropPendingPlay()
            return
        }
        val members = findMembersList(main, member)
        val index = members.indexOfFirst { it.url == member.url }.coerceAtLeast(0)

        if (codecStore.unsupportedVideo(member) != null || isUnsupportedCodec(member)) {
            dropPendingPlay()
            showError(main, R.string.error_unsupported_codec, R.string.action_back, "err_codec", retries = false)
            return
        }

        val size = history?.size_bytes ?: StorageGuard.estimateSizeBytes(member)

        if (application.storageChoice == "tv" && size != null &&
            !application.localLibrary.hasAllocation(member.url, pendingFileIndex) && !storageAllows(size)
        ) {
            dropPendingPlay()
            return
        }

        pendingAudio = audio
        pendingMember = member
        pendingMembers = members
        pendingIndex = index
        pendingCwEntry = history
        ensureErrorListener(main)
        if (knownMagnet != null) {
            diagnostic { Log.i(TAG, "play with known magnet") }
            playJob?.cancel()
            playJob = null
            startPlayback(
                main,
                members,
                index,
                knownMagnet,
                member,
                torrentBase64 = null,
                resumeMs = resumeMs,
                resumePlaybackByte = resumeByte,
            )
            return
        }
        startPlayAttempt(main) { generation ->
            if (!pendingPlay.isCurrent(generation)) return@startPlayAttempt
            if (!prepareMagnetSource(main, generation)) return@startPlayAttempt
            if (!pendingPlay.isCurrent(generation)) return@startPlayAttempt
            fetchMagnetAndPlay(
                main,
                member,
                members,
                index,
                resumeMs = pendingResumeMs,
                persistMagnetUrl = history?.release_url,
                resumePlaybackByte = pendingResumeByte,
                generation = generation,
            )
        }
    }

    override fun onAuthCancelled() {
        diagnostic { Log.i(TAG, "auth cancelled; dropped pending play") }
        dropPendingPlay()
    }

    override fun onDetailsClosed(releaseUrl: String) {
        if (pendingMember?.url != releaseUrl) return
        diagnostic { Log.i(TAG, "details closed; dropped pending play") }
        dropPendingPlay()
    }

    override fun onDetailsOpened(releaseUrl: String) {
        val pendingUrl = pendingMember?.url ?: return
        if (pendingUrl == releaseUrl) return
        diagnostic { Log.i(TAG, "different film opened; dropped pending play") }
        dropPendingPlay()
    }

    override fun onHostDestroyed() {
        dropPendingPlay()
    }

    override fun onAuthFinished() {
        if (authRetryUsed) return
        val generation = pendingPlay.continueAfterAuth() ?: return
        val main = activityTracker.currentMainActivity()
        val member = pendingMember
        val members = pendingMembers
        if (main == null || member == null || members == null) {
            dropPendingPlay()
            return
        }
        authRetryUsed = true
        playJob?.cancel()
        playJob = main.lifecycleScope.launch {
            try {
                fetchMagnetAndPlay(
                    main,
                    member,
                    members,
                    pendingIndex,
                    resumeMs = pendingResumeMs,
                    persistMagnetUrl = pendingCwEntry?.release_url,
                    resumePlaybackByte = pendingResumeByte,
                    generation = generation,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                diagnostic { Log.w(TAG, "play failed: ${e.javaClass.simpleName}") }
                if (pendingPlay.isCurrent(generation)) {
                    showError(main, R.string.error_playback_generic, R.string.action_retry, "err_play", true)
                }
            }
        }
    }

    private suspend fun prepareMagnetSource(main: MainActivity, generation: Int): Boolean {
        val settings = application.settingsRepository.settings.first()
        if (!pendingPlay.isCurrent(generation)) return false
        if (magnetFetchMode(settings.searchViaHomeNode) == MagnetFetchMode.TvDirect) return true
        if (!pendingPlay.isCurrent(generation)) return false
        return when (nodeRepository.status.value) {
            NodeStatus.Unreachable -> {
                showError(main, R.string.error_node_unavailable, R.string.action_retry, "err_node_magnet", retries = true)
                false
            }
            NodeStatus.RutrackerUnreachable -> {
                showError(main, R.string.node_upstream, R.string.action_retry, "err_rt_magnet", retries = true)
                false
            }
            NodeStatus.AuthRequired -> {
                showError(main, R.string.error_sign_in_required, R.string.action_ok, "err_auth_magnet", retries = false)
                false
            }
            else -> true
        }
    }

    private fun storageAllows(size: Long): Boolean {
        val main = activityTracker.currentMainActivity() ?: return false
        val available = DeviceVolumes.freeBytes(application.filesDir)
        val budget = StorageGuard.streamBudgetBytes(available)
        if (StorageGuard.isTooLargeForTv(size, available)) {
            diagnostic { Log.i(TAG, "too large size=$size available=$available budget=$budget") }
            showError(main, R.string.error_too_large_for_tv, R.string.action_back, "err_too_large", retries = false)
            return false
        }
        diagnostic { Log.i(TAG, "storage ok size=$size available=$available budget=$budget") }
        return true
    }

    private fun dropPendingPlay() {
        pendingPlay.cancel()
        playJob?.cancel()
        playJob = null
        pendingMember = null
        pendingMembers = null
        pendingCwEntry = null
        pendingFileIndex = -1
        pendingResumeMs = 0L
        pendingResumeByte = 0L
        armedFileIndex = -1
        armedResumeMs = 0L
        armedResumeByte = 0L
        armedMagnet = null
        queuedAudio = null
        pendingAudio = null
        authRetryUsed = false
    }

    private fun startPlayAttempt(main: MainActivity, block: suspend (generation: Int) -> Unit) {
        val generation = pendingPlay.begin()
        authRetryUsed = false
        playJob?.cancel()
        playJob = main.lifecycleScope.launch {
            try {
                block(generation)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                diagnostic { Log.w(TAG, "play failed: ${e.javaClass.simpleName}") }
                if (pendingPlay.isCurrent(generation)) {
                    showError(main, R.string.error_playback_generic, R.string.action_retry, "err_play", true)
                }
            }
        }
    }

    private suspend fun fetchMagnetAndPlay(
        main: MainActivity,
        member: ReleaseMember,
        members: List<ReleaseMember>,
        index: Int,
        resumeMs: Long,
        persistMagnetUrl: String? = null,
        resumePlaybackByte: Long = 0L,
        generation: Int,
    ) {
        if (!pendingPlay.isCurrent(generation)) return
        val settings = application.settingsRepository.settings.first()
        if (!pendingPlay.isCurrent(generation)) return
        if (magnetFetchMode(settings.searchViaHomeNode) == MagnetFetchMode.TvDirect) {
            fetchMagnetOnTv(
                main,
                member,
                members,
                index,
                resumeMs,
                persistMagnetUrl,
                settings,
                resumePlaybackByte,
                generation,
            )
            return
        }
        val baseUrl = nodeRepository.configuredBaseUrl.value
        if (baseUrl.isNullOrBlank()) {
            showErrorIfCurrent(main, generation, R.string.error_node_unavailable, R.string.action_retry, "err_node_magnet", true)
            return
        }
        var result = nodeApi.magnet(baseUrl, member.url, includeTorrent = false)
        if (result is ApiCallResult.Err && result.failure.code == "UPSTREAM_TIMEOUT") {
            result = nodeApi.magnet(baseUrl, member.url, includeTorrent = true)
        }
        if (!pendingPlay.isCurrent(generation)) return
        when (result) {
            is ApiCallResult.Ok -> {
                val magnet = result.data.magnet
                if (magnet.isBlank()) {
                    showErrorIfCurrent(main, generation, R.string.error_playback_generic, R.string.action_retry, "err_magnet_empty", true)
                    return
                }
                if (persistMagnetUrl != null) {
                    continueWatchingRepository.updateMagnet(persistMagnetUrl, magnet)
                    if (pendingCwEntry?.release_url == persistMagnetUrl) {
                        pendingCwEntry = pendingCwEntry?.copy(magnet_uri = magnet)
                    }
                }
                val includeBlob = result.data.torrentBase64
                startPlayback(
                    main,
                    members,
                    index,
                    magnet,
                    member,
                    includeBlob,
                    resumeMs,
                    resumePlaybackByte = resumePlaybackByte,
                    generation = generation,
                )
            }
            is ApiCallResult.Err -> mapMagnetError(main, result.failure.code, result.failure.retryable, generation)
        }
    }

    private suspend fun fetchMagnetOnTv(
        main: MainActivity,
        member: ReleaseMember,
        members: List<ReleaseMember>,
        index: Int,
        resumeMs: Long,
        persistMagnetUrl: String?,
        settings: org.tvtorrentplayer.tv.data.AppSettings,
        resumePlaybackByte: Long = 0L,
        generation: Int,
    ) {
        if (!pendingPlay.isCurrent(generation)) return
        val topicId = topicIdFromReleaseUrl(member.url)
        if (topicId == null) {
            showErrorIfCurrent(main, generation, R.string.error_playback_generic, R.string.action_retry, "err_magnet_generic", true)
            return
        }
        diagnostic { Log.i(TAG, "Requesting magnet") }
        val fetched = withContext(Dispatchers.IO) {
            TvDirectMagnetFetcher(application, application.ruTrackerAuthHeadersProvider)
                .fetch(topicId, settings)
        }
        diagnostic { Log.i(TAG, "magnet fetch result=${fetched::class.simpleName}") }
        if (!currentCoroutineContext().isActive) return
        if (!pendingPlay.isCurrent(generation)) {
            diagnostic { Log.i(TAG, "ignored stale magnet fetch") }
            return
        }
        when (fetched) {
            is TvMagnetFetch.Ready -> {
                if (persistMagnetUrl != null) {
                    continueWatchingRepository.updateMagnet(persistMagnetUrl, fetched.magnet)
                    if (pendingCwEntry?.release_url == persistMagnetUrl) {
                        pendingCwEntry = pendingCwEntry?.copy(magnet_uri = fetched.magnet)
                    }
                }
                startPlayback(
                    main,
                    members,
                    index,
                    fetched.magnet,
                    member,
                    torrentBase64 = null,
                    resumeMs = resumeMs,
                    resumePlaybackByte = resumePlaybackByte,
                    generation = generation,
                )
            }
            TvMagnetFetch.NeedSignIn -> promptAuth(main, signIn = true, generation = generation)
            TvMagnetFetch.NeedClearance -> promptAuth(main, signIn = false, generation = generation)
            TvMagnetFetch.Unavailable ->
                showErrorIfCurrent(main, generation, R.string.error_rutracker_unreachable, R.string.action_retry, "err_rt_magnet", true)
            TvMagnetFetch.NoMagnet ->
                showErrorIfCurrent(main, generation, R.string.error_playback_generic, R.string.action_retry, "err_magnet_empty", true)
        }
    }

    private fun promptAuth(main: MainActivity, signIn: Boolean, generation: Int) {
        if (!pendingPlay.isCurrent(generation)) return
        if (authRetryUsed) {
            val message = if (signIn) R.string.error_sign_in_required else R.string.error_rutracker_unreachable
            showError(main, message, R.string.action_ok, "err_auth_magnet", retries = false)
            return
        }
        if (!pendingPlay.armAuth(generation)) return
        if (signIn) main.openRuTrackerSignIn() else main.startCloudflareClearance()
    }

    private fun mapMagnetError(main: MainActivity, code: String, retryable: Boolean, generation: Int) {
        if (!pendingPlay.isCurrent(generation)) return
        val (message, action, tag) = when (code) {
            "RELEASE_NOT_FOUND" -> Triple(R.string.error_release_not_available, R.string.action_back, "err_release_nf")
            "RUTRACKER_UNAVAILABLE" -> Triple(R.string.node_upstream, R.string.action_retry, "err_rt_magnet")
            "RUTRACKER_AUTH_REQUIRED" -> Triple(R.string.error_sign_in_required, R.string.action_ok, "err_auth_magnet")
            "UPSTREAM_TIMEOUT" -> Triple(R.string.error_upstream_timeout, R.string.action_retry, "err_timeout_magnet")
            "NODE_UNREACHABLE" -> Triple(R.string.error_node_unavailable, R.string.action_retry, "err_node_magnet")
            else -> Triple(R.string.error_playback_generic, R.string.action_retry, "err_magnet_generic")
        }
        showError(main, message, action, tag, retries = retryable && action != R.string.action_back)
    }

    private fun showErrorIfCurrent(
        main: MainActivity,
        generation: Int,
        message: Int,
        action: Int,
        tag: String,
        retries: Boolean,
    ) {
        if (!pendingPlay.isCurrent(generation)) return
        showError(main, message, action, tag, retries)
    }

    private fun startPlayback(
        main: MainActivity,
        members: List<ReleaseMember>,
        index: Int,
        magnet: String,
        member: ReleaseMember,
        torrentBase64: String? = null,
        resumeMs: Long = 0L,
        resumePlaybackByte: Long = 0L,
        generation: Int? = null,
    ) {
        if (generation != null && !pendingPlay.isCurrent(generation)) {
            diagnostic { Log.i(TAG, "ignored stale playback") }
            pendingAudio = null
            return
        }
        if (main.isFinishing || main.isDestroyed) {
            diagnostic { Log.i(TAG, "ignored playback on finished activity") }
            pendingAudio = null
            return
        }
        val openKey = "$pendingFileIndex|${member.url}"
        val now = android.os.SystemClock.elapsedRealtime()
        if (openedKey == openKey && now - openedAtMs < 2_000L) {
            diagnostic { Log.i(TAG, "ignored repeat play") }
            pendingAudio = null
            return
        }
        openedKey = openKey
        openedAtMs = now
        val membersJson = json.encodeToString(ListSerializer(ReleaseMember.serializer()), members)
        val history = pendingCwEntry?.takeIf { it.release_url == member.url }
        val title = history?.display_title?.takeIf { it.isNotBlank() }
            ?: member.record?.cleanTitle
            ?: member.titleRaw
        diagnostic { Log.i(TAG, "start playback title=${title.take(80)}") }
        val audio = pendingAudio
        pendingAudio = null
        val intent = Intent(main, PlaybackActivity::class.java).apply {
            putExtra(PlaybackActivity.EXTRA_MEMBERS_JSON, membersJson)
            putExtra(PlaybackActivity.EXTRA_SELECTED_INDEX, index)
            putExtra(PlaybackActivity.EXTRA_MAGNET, magnet)
            putExtra(PlaybackActivity.EXTRA_TORRENT_BASE64, torrentBase64)
            putExtra(PlaybackActivity.EXTRA_RELEASE_URL, member.url)
            putExtra(PlaybackActivity.EXTRA_TITLE, title)
            putExtra(
                PlaybackActivity.EXTRA_POSTER,
                history?.poster_url?.takeIf { it.isNotBlank() } ?: member.record?.posterUrl,
            )
            putExtra(PlaybackActivity.EXTRA_RESUME_POSITION_MS, resumeMs)
            putExtra(PlaybackActivity.EXTRA_RESUME_PLAYBACK_BYTE, resumePlaybackByte.coerceAtLeast(0L))
            putExtra(PlaybackActivity.EXTRA_FILE_INDEX, pendingFileIndex)
            if (audio != null && audio.language.isNotBlank()) {
                putExtra(PlaybackActivity.EXTRA_AUDIO_LANGUAGE, audio.language)
            }
            if (audio != null && !audio.kind.isNullOrBlank()) {
                putExtra(PlaybackActivity.EXTRA_AUDIO_KIND, audio.kind)
            }
            history?.clean_title?.let { putExtra(PlaybackActivity.EXTRA_CW_CLEAN_TITLE, it) }
            history?.year?.let { putExtra(PlaybackActivity.EXTRA_CW_YEAR, it) }
            history?.member_json?.let { putExtra(PlaybackActivity.EXTRA_CW_MEMBER_JSON, it) }
        }
        main.startActivity(intent)
        pendingPlay.cancel()
        pendingMember = null
        pendingMembers = null
        pendingCwEntry = null
    }

    private fun isUnsupportedCodec(member: ReleaseMember): Boolean {
        val record = member.record ?: return false
        if (member.normalizeError?.code in setOf("LLM_ERROR", "LLM_INVALID_OUTPUT")) return false
        return !codecStore.isCodecSupported(
            record.videoCodec,
            record.qualityTags.ifEmpty { member.qualityTags },
            member.titleRaw,
        )
    }

    private fun showError(main: MainActivity, message: Int, action: Int, tag: String, retries: Boolean) {
        if (main.isFinishing || main.isDestroyed) return
        val hint = when (message) {
            R.string.error_node_unavailable -> main.getString(R.string.node_retry_hint)
            R.string.node_upstream -> main.getString(R.string.node_upstream_hint)
            else -> null
        }
        main.showErrorOverlay(
            ErrorStateFragment.newInstance(
                main.getString(message),
                main.getString(action),
                retries,
                hint = hint,
                showSettings = hint != null,
                requestKey = PLAYBACK_ERROR_REQUEST,
            ),
            tag,
        )
    }

    private fun ensureErrorListener(main: MainActivity) {
        main.supportFragmentManager.setFragmentResultListener(PLAYBACK_ERROR_REQUEST, main) { _, bundle ->
            if (bundle.getBoolean(ErrorStateFragment.RESULT_DISMISSED) ||
                !bundle.getBoolean(ErrorStateFragment.RESULT_ACTION)
            ) {
                if (bundle.getBoolean(ErrorStateFragment.RESULT_DISMISSED)) dropPendingPlay()
                return@setFragmentResultListener
            }
            val retry = bundle.getBoolean(ErrorStateFragment.RESULT_PRIMARY_RETRIES, true)
            val member = pendingMember
            val members = pendingMembers
            val index = pendingIndex
            val cw = pendingCwEntry
            if (!retry || member == null || members == null) {
                dropPendingPlay()
                return@setFragmentResultListener
            }
            startPlayAttempt(main) { generation ->
                if (application.settingsRepository.settings.first().searchViaHomeNode) {
                    nodeRepository.refreshHealth().join()
                    if (!pendingPlay.isCurrent(generation)) return@startPlayAttempt
                }
                val storedMagnet = when {
                    cw == null -> null
                    !cw.magnet_uri.isNullOrBlank() -> cw.magnet_uri
                    else -> continueWatchingRepository.get(cw.release_url)?.magnet_uri
                }?.takeIf { it.isNotBlank() }
                if (storedMagnet != null) {
                    startPlayback(
                        main,
                        members,
                        index,
                        storedMagnet,
                        member,
                        resumeMs = pendingResumeMs,
                        resumePlaybackByte = pendingResumeByte,
                        generation = generation,
                    )
                } else if (pendingPlay.isCurrent(generation)) {
                    fetchMagnetAndPlay(
                        main,
                        member,
                        members,
                        index,
                        resumeMs = pendingResumeMs,
                        persistMagnetUrl = cw?.release_url,
                        resumePlaybackByte = pendingResumeByte,
                        generation = generation,
                    )
                }
            }
        }
    }

    private fun findMembersList(main: MainActivity, member: ReleaseMember): List<ReleaseMember> {
        val frag = main.supportFragmentManager.findFragmentByTag("release_details")
        val raw = frag?.arguments?.getString("members_json")
        if (!raw.isNullOrBlank()) {
            return try {
                json.decodeFromString(ListSerializer(ReleaseMember.serializer()), raw)
            } catch (e: Exception) {
                diagnostic { Log.w(TAG, "Failed to read members_json from details", e) }
                listOf(member)
            }
        }
        return listOf(member)
    }

    private data class AudioPick(val language: String, val kind: String?)

    companion object {
        private const val TAG = "RealPlaybackGate"
        const val PLAYBACK_ERROR_REQUEST = "playback_gate_error"
    }
}
