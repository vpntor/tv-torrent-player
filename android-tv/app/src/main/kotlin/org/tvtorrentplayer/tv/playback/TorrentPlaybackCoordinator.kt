package org.tvtorrentplayer.tv.playback

import org.tvtorrentplayer.tv.diagnostic
import android.util.Log
import androidx.media3.common.Player
import com.frostwire.jlibtorrent.TorrentHandle
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.download.checking
import com.frostwire.jlibtorrent.TorrentStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.search.ReleaseMember
import java.util.concurrent.atomic.AtomicBoolean

class TorrentPlaybackCoordinator(
    private val scope: CoroutineScope,
    private val session: TorrentPlaySession,
    private val member: ReleaseMember,
    private val engine: TorrentEngine,
    private val onPanel: (PlaybackPanel) -> Unit,
) {
    private val _chip = MutableStateFlow(PlaybackChipState(TorrentPlaybackLabel.Starting))
    val chip: StateFlow<PlaybackChipState> = _chip.asStateFlow()

    private var monitorJob: Job? = null
    private var sessionStartedAt = 0L
    private var heldRate: Long? = null
    private var slowSince: Long? = null
    private var noPeersSince: Long? = null
    private var player: Player? = null
    private val windowSlide = AtomicBoolean(false)
    private var bufferAheadRequiredMs = PlaybackTuning.START_BUFFER_SECONDS * 1000L
    private var inRebufferRecovery = false
    private var activeStallPanel: PlaybackPanel = PlaybackPanel.None
    private val rateSamples = ArrayDeque<Long>()
    @Volatile private var prepareAllowed = false
    private var onMayPrepare: (() -> Unit)? = null
    private var lastPositionMs = -1L
    private var peerLogTick = 0
    private var restoredRates = false
    private var titleComplete = false
    private var currentDownloadLimit = 0
    var transportVisible = false
    var viewerPaused = false
    private var positionRevision = 0

    fun begin(playByte: Long, onMayPrepare: () -> Unit) {
        this.onMayPrepare = onMayPrepare
        sessionStartedAt = System.currentTimeMillis()
        rateSamples.clear()
        heldRate = null
        session.playbackByte = playByte.coerceAtLeast(0L)
        session.onPictureRead = read@{ byte, ticket ->
            if (!PlaybackSeekPriority.acceptRange(
                    session.playbackByte, byte, session.seekLockByte, session.pictureReads.superseded(ticket),
                )) return@read

            session.mediaReadByte = byte
            session.seekLockByte = -1L
            engine.reprioritizeAroundByteOffset(session, byte, explicitSeek = true)
        }
        if (monitorJob?.isActive != true) startMonitor()
    }

    fun onUserSeek(positionMs: Long, durationMs: Long) {
        invalidateCoverage()
        val target = positionMs.coerceAtLeast(0L)
        session.pictureReads.open()
        val fileSize = session.playbackLength()
        val mapped = PlaybackByteOffset.windowByteForSeek(
            positionMs = target,
            playerDurationMs = durationMs,
            fileSize = fileSize,
            currentWindowByte = session.playbackByte,
        )
        val catalog = PlaybackByteOffset.estimateByteOffset(target, fileSize, member)
        val byte = when {
            target <= 0L && durationMs > 0L -> 0L
            durationMs > 0L && mapped > 0L -> mapped
            catalog > 0L -> catalog
            else -> mapped
        }
        diagnostic { Log.i(TAG, "user seek positionMs=$target byte=$byte durationMs=$durationMs") }
        session.seekLockByte = byte
        scope.launch(Dispatchers.IO) { engine.hintSeek(session, byte) }
        bufferAheadRequiredMs = PlaybackTuning.REBUFFER_RECOVER_SECONDS * 1000L
        inRebufferRecovery = true
    }

    fun attachPlayer(exoPlayer: Player) {
        player = exoPlayer
        emitStallPanel(PlaybackPanel.None)
        exoPlayer.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                updateFromPlayer()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateFromPlayer()
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                invalidateCoverage()

                bufferAheadRequiredMs = PlaybackTuning.REBUFFER_RECOVER_SECONDS * 1000L
                inRebufferRecovery = true
            }
            })
        if (monitorJob?.isActive != true) startMonitor()
    }

    private fun invalidateCoverage() {
        positionRevision++
        _chip.value = _chip.value.copy(coverage = null)
    }

    private fun startMonitor() {
        if (sessionStartedAt == 0L) sessionStartedAt = System.currentTimeMillis()
        monitorJob?.cancel()
        monitorJob = scope.launch {

            var initial = session.publishedStatus
            while (isActive) {
                pollTorrent(initial)
                initial = null
                delay(500)
            }
        }
    }

    private suspend fun pollTorrent(initial: TorrentStatus?) {
        if (initial == null) slideWindowToPlayback()
        val handle: TorrentHandle = session.handle

        val reading = player?.let {
            it.playWhenReady || it.isLoading || it.playbackState == Player.STATE_BUFFERING
        } == true
        val duration = if (session.playChain.size == 1) player?.duration ?: 0L else 0L
        val revision = positionRevision
        val measureCoverage = transportVisible && player != null
        val shared = session.keepWholeFile && session.selection.hasBackground
        var finished = false
        var coverage: PlaybackCoverage? = null

        val status = kotlinx.coroutines.withContext(Dispatchers.IO) {
            if (!handle.isValid) return@withContext null
            val status = initial ?: runCatching { session.refreshStatus() }.getOrNull() ?: return@withContext null
            if (!status.checking() && isActive) {

                val showCoverage = measureCoverage && session.seekLockByte < 0 && session.ignoreReadPast < 0
                val title = if (showCoverage || (shared && !titleComplete)) engine.playbackCoverage(session, status) else null
                if (showCoverage) coverage = title
                finished = if (shared) titleComplete || title?.complete == true else status.isFinished
                val cursor = PlaybackWindowAnchor.reserveFrom(
                    session.mediaReadByte, session.playbackByte, session.playbackLength(),
                )
                val available = if (reading) {
                    engine.contiguousHaveFrom(session, cursor, status.pieces(), PlaybackReadBudget.MAX_LOOKAHEAD)
                } else 0L
                val slowAt = session.slowReadAtMs
                val limit = PlaybackReadBudget.downloadLimit(
                    session.playbackLength(), duration, available,
                    if (slowAt < 0L) Long.MAX_VALUE else android.os.SystemClock.elapsedRealtime() - slowAt,
                    reading && session.seekLockByte < 0L,
                )
                if (limit != currentDownloadLimit && isActive && handle.isValid) {
                    handle.setDownloadLimit(limit)
                    currentDownloadLimit = limit
                    diagnostic { Log.i(TAG, "playback download limit=$limit diskAhead=$available") }
                }
            }
            status
        } ?: return
        if (status.errorCode().value() != 0) {
            diagnostic { Log.w(TAG, "torrent stopped with error code=${status.errorCode().value()}") }
            emitStallPanel(PlaybackPanel.Error(R.string.playback_transfer_error, R.string.action_retry, true))
            monitorJob?.cancel()
            return
        }
        if (status.checking()) {
            titleComplete = false
            if (_chip.value.coverage != null) invalidateCoverage()
            noPeersSince = null
            slowSince = null
            sessionStartedAt = System.currentTimeMillis()
            emitStallPanel(PlaybackPanel.WaitForPlayback(
                phase = PlaybackPanel.WaitForPlayback.Phase.Checking,
                rateBytesPerSec = 0L, peers = 0,
                checkedPercent = (status.progressPpm() / 10000).coerceIn(0, 100),
            ))
            return
        }
        titleComplete = session.keepWholeFile && finished && !session.urgentOnly
        if (titleComplete && !restoredRates) {
            restoredRates = true
            scope.launch(Dispatchers.IO) { engine.restoreBackgroundRates() }
        }
        val downRate = if (shared && titleComplete) 0L else status.downloadPayloadRate().toLong()
        pushRate(downRate)
        val peers = status.numPeers()
        peerLogTick++
        if (peerLogTick % 4 == 0) {
            diagnostic { Log.i(TAG, "torrent peers=$peers rate=$downRate state=${status.state()}") }
        }
        val bufferAhead = bufferAheadMs()
        val now = System.currentTimeMillis()
        val inWarmup = now - sessionStartedAt < PlaybackTuning.STARTING_WARMUP_MS
        if (player == null) {
            pollBeforePlayer(status, peers, now, inWarmup)
            return
        }
        if (activeStallPanel is PlaybackPanel.WaitForPlayback) {
            activeStallPanel = PlaybackPanel.None
            onPanel(PlaybackPanel.None)
        }
        val p = player
        if (inRebufferRecovery && p != null && p.playbackState == Player.STATE_READY &&
            (bufferAhead >= bufferAheadRequiredMs || p.isPlaying)) {
            inRebufferRecovery = false
            bufferAheadRequiredMs = PlaybackTuning.REBUFFER_THRESHOLD_SECONDS * 1000L
        }

        val positionMs = p?.currentPosition ?: 0L
        val positionAdvanced = lastPositionMs >= 0L && positionMs > lastPositionMs
        lastPositionMs = positionMs
        val playingThrough = PlaybackProgress.isPlayingThrough(
            positionAdvanced = positionAdvanced,
            readyAndPlaying = p != null &&
                p.playbackState == Player.STATE_READY &&
                p.isPlaying,
            bufferAheadMs = bufferAhead,
            peers = peers,
        )

        val waitingForDisk = viewerPaused || (p?.playWhenReady == false &&
            p.playbackState == Player.STATE_READY && bufferAhead >= PlaybackTuning.START_BUFFER_SECONDS * 1000L)
        val waitingForPeers = PlaybackProgress.waitingForPeers(
            peers = peers, advancing = positionAdvanced, finished = finished,
            paused = waitingForDisk, ended = p?.playbackState == Player.STATE_ENDED,
        )

        if (!waitingForPeers) {
            noPeersSince = null
            if (activeStallPanel is PlaybackPanel.NoPeers) {
                activeStallPanel = PlaybackPanel.None
                onPanel(PlaybackPanel.None)
            }
        }
        if (waitingForPeers && noPeersSince == null) noPeersSince = now
        val noPeersLongEnough = noPeersSince?.let { now - it >= PlaybackTuning.STALL_NO_PEERS_MS } == true
        if (playingThrough || !isSlowRate(downRate) || finished || waitingForDisk || peers == 0 || p?.playbackState == Player.STATE_ENDED) {
            slowSince = null
            if (activeStallPanel is PlaybackPanel.SlowDownload) {
                activeStallPanel = PlaybackPanel.None
                onPanel(PlaybackPanel.None)
            }
        }

        val slowLongEnough = !inWarmup && !waitingForDisk && !finished && peers > 0 && p?.playbackState != Player.STATE_ENDED &&
            !playingThrough && isSlow(downRate, now)

        val label = when {
            p?.playbackState == Player.STATE_ENDED || titleComplete -> TorrentPlaybackLabel.Completed
            !playingThrough && !inWarmup && !waitingForDisk && noPeersLongEnough -> {
                emitStallPanel(PlaybackPanel.NoPeers)
                TorrentPlaybackLabel.StalledNoPeers
            }
            slowLongEnough -> {
                emitStallPanel(PlaybackPanel.SlowDownload)
                TorrentPlaybackLabel.StalledSlow
            }
            inRebufferRecovery || needsBuffer(bufferAhead) -> TorrentPlaybackLabel.Buffering
            inWarmup && (p == null || p.playbackState != Player.STATE_READY) -> TorrentPlaybackLabel.Starting
            p?.isPlaying == true -> TorrentPlaybackLabel.Playing
            p != null && p.playbackState == Player.STATE_READY && !p.isPlaying && !p.playWhenReady -> TorrentPlaybackLabel.Paused
            else -> TorrentPlaybackLabel.Starting
        }

        _chip.value = PlaybackChipState(
            label = label,
            detail = status.state().toString(),
            downloadBytesPerSec = downRate,
            peers = peers,
            bufferAheadMs = bufferAhead,
            coverage = if (revision == positionRevision && transportVisible) coverage else null,
        )
    }

    private fun pollBeforePlayer(
        status: TorrentStatus,
        peers: Int,
        now: Long,
        inWarmup: Boolean,
    ) {
        val noPeersLongEnough = peers == 0 && run {
            if (noPeersSince == null) noPeersSince = now
            now - (noPeersSince ?: now) >= PlaybackTuning.STALL_NO_PEERS_MS
        }
        if (peers > 0) noPeersSince = null
        val live = averageRate()
        val downloaded = status.totalWantedDone()
        val wanted = status.totalWanted()
        val held = PlaybackWait.holdRate(
            liveAverage = live,
            heldAverage = heldRate,
            downloadedBytes = downloaded,
            wantedBytes = wanted,
            aheadBudget = session.aheadBytes,
        )
        heldRate = held.heldBytesPerSec
        val rate = if (peers > 0) held.rateBytesPerSec else 0L
        val fileSize = session.playbackLength()
        val contiguous = engine.contiguousHaveFrom(session, session.playbackByte, status.pieces(), PlaybackReadBudget.MAX_LOOKAHEAD)
        val fileComplete = PlaybackWait.remainderIsLocal(
            contiguousFromPlay = contiguous,
            fileSize = fileSize,
            playByte = session.playbackByte,
        )
        val headerPresent = if (session.playbackByte == 0L) contiguous > 0L else
            engine.contiguousHaveFrom(session, 0L, status.pieces(), 1L) > 0L
        if (!inWarmup && noPeersLongEnough && !fileComplete && !headerPresent) {
            emitStallPanel(PlaybackPanel.NoPeers)
            _chip.value = PlaybackChipState(
                label = TorrentPlaybackLabel.StalledNoPeers,
                detail = status.state().toString(),
                downloadBytesPerSec = rate,
                peers = peers,
            )
            return
        }
        val probeDone = now - sessionStartedAt >= PlaybackTuning.SPEED_PROBE_MS
        _chip.value = PlaybackChipState(
            label = TorrentPlaybackLabel.Starting,
            detail = status.state().toString(),
            downloadBytesPerSec = rate,
            peers = peers,
        )
        if (fileComplete || PlaybackWait.canPrepare(headerPresent, contiguous, peers, probeDone)) {
            if (!prepareAllowed) {
                prepareAllowed = true
                onMayPrepare?.invoke()
            }
            return
        }

        emitStallPanel(PlaybackPanel.WaitForPlayback(
            phase = if (peers == 0) PlaybackPanel.WaitForPlayback.Phase.Connecting
                else PlaybackPanel.WaitForPlayback.Phase.Measuring,
            rateBytesPerSec = rate,
            peers = peers,
        ))
    }

    fun diskWaitSeconds(positionMs: Long, durationMs: Long): Long {
        if (durationMs <= 0L || positionMs >= durationMs || session.playChain.size > 1) return 0
        val status = session.publishedStatus ?: return 0
        if (titleComplete || status.isFinished || status.numPeers() == 0) return 0
        val size = session.playbackLength()
        val position = PlaybackWindowAnchor.reserveFrom(
            session.mediaReadByte, session.playbackByte, size,
        )
        val ahead = engine.contiguousHaveFrom(session, position, status.pieces(), PlaybackReadBudget.MAX_LOOKAHEAD)
        return PlaybackWait.diskWaitSeconds(size, durationMs, position, ahead, averageRate(), session.aheadBytes)
    }

    private fun pushRate(rate: Long) {
        rateSamples.addLast(rate)
        while (rateSamples.size > PlaybackTuning.SPEED_PROBE_SAMPLES) {
            rateSamples.removeFirst()
        }
    }

    private fun averageRate(): Long {
        if (rateSamples.isEmpty()) return 0L
        return rateSamples.sum() / rateSamples.size
    }

    private fun emitStallPanel(panel: PlaybackPanel) {
        if (activeStallPanel != panel) {
            activeStallPanel = panel
            onPanel(panel)
        }
    }

    private fun isSlow(downRate: Long, now: Long): Boolean {
        if (!isBelowSlowThreshold(downRate)) return false
        if (slowSince == null) slowSince = now
        return now - (slowSince ?: now) >= PlaybackTuning.STALL_SLOW_WINDOW_MS
    }

    private fun isSlowRate(downRate: Long): Boolean = isBelowSlowThreshold(downRate)

    private fun isBelowSlowThreshold(downRate: Long): Boolean {
        val durationMin = member.record?.durationMinutes
        val threshold = if (durationMin != null && durationMin > 0) {
            targetBitrateBytesPerSec()
        } else {
            PlaybackTuning.SLOW_SPEED_FLOOR_BYTES_PER_SEC.toLong()
        }
        return downRate < threshold
    }

    private fun targetBitrateBytesPerSec(): Long {
        val durationMin = member.record?.durationMinutes ?: return PlaybackTuning.SLOW_SPEED_FLOOR_BYTES_PER_SEC.toLong()
        val size = session.playbackLength().takeIf { it > 0 }
            ?: StorageGuard.estimateSizeBytes(member)
            ?: return PlaybackTuning.SLOW_SPEED_FLOOR_BYTES_PER_SEC.toLong()
        if (durationMin <= 0) return PlaybackTuning.SLOW_SPEED_FLOOR_BYTES_PER_SEC.toLong()
        return (size / (durationMin * 60L)).coerceAtLeast(PlaybackTuning.SLOW_SPEED_FLOOR_BYTES_PER_SEC.toLong())
    }

    private fun needsBuffer(bufferAhead: Long): Boolean {
        val player = player ?: return true
        if (player.playbackState != Player.STATE_READY) return true
        return bufferAhead < bufferAheadRequiredMs
    }

    private fun bufferAheadMs(): Long {
        val player = player ?: return 0
        val buffered = player.bufferedPosition - player.currentPosition
        return buffered.coerceAtLeast(0)
    }

    private fun slideWindowToPlayback() {
        if (!windowSlide.compareAndSet(false, true)) return

        val byteOffset = PlaybackSeekPriority.windowWhileSeeking(
            playbackByte = session.playbackByte,
            mediaReadByte = session.mediaReadByte,
            aheadBytes = session.aheadBytes,
            keepBehindBytes = PlaybackTuning.STREAM_KEEP_BEHIND_BYTES,
            seekLockByte = session.seekLockByte,
        )
        scope.launch(Dispatchers.IO) {
            try {
                engine.reprioritizeAroundByteOffset(session, byteOffset)
            } finally {
                windowSlide.set(false)
            }
        }
    }

    private fun updateFromPlayer() {
        val p = player ?: return
        if (p.playbackState == Player.STATE_BUFFERING) {
            _chip.value = _chip.value.copy(label = TorrentPlaybackLabel.Buffering, bufferAheadMs = bufferAheadMs())
        }
    }

    fun cancel() {
        monitorJob?.cancel()
        session.onPictureRead = null
        player = null
    }

    companion object {
        private const val TAG = "TorrentPlayback"
    }
}
