package org.tvtorrentplayer.tv.playback

import org.tvtorrentplayer.tv.diagnostic
import android.content.Context
import android.os.StatFs
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.download.DeviceVolumes
import org.tvtorrentplayer.tv.download.DownloadSelection
import org.tvtorrentplayer.tv.download.LibraryPlayback
import org.tvtorrentplayer.tv.download.PlaybackDownload
import org.tvtorrentplayer.tv.download.TorrentParts
import org.tvtorrentplayer.tv.download.TorrentSelection
import org.tvtorrentplayer.tv.series.InfoHashHex
import org.tvtorrentplayer.tv.series.SeriesMetadataReader
import android.util.Base64
import android.util.Log
import com.frostwire.jlibtorrent.Priority
import com.frostwire.jlibtorrent.SessionManager
import com.frostwire.jlibtorrent.SettingsPack
import com.frostwire.jlibtorrent.TorrentFlags
import com.frostwire.jlibtorrent.TorrentHandle
import com.frostwire.jlibtorrent.TorrentInfo
import com.frostwire.jlibtorrent.TorrentStatus
import org.tvtorrentplayer.tv.download.checking
import com.frostwire.jlibtorrent.swig.session_handle
import com.frostwire.jlibtorrent.swig.settings_pack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import org.tvtorrentplayer.tv.vpn.PhysicalBind
import org.tvtorrentplayer.tv.vpn.PhysicalNetworkBinder

internal class MissingTorrentMetadata : java.io.IOException()

class TorrentEngine(context: Context) {
    private var cacheDir: File? = null
    private val appContext = context.applicationContext
    private val sessionManager = SessionManager(false)
    private val activeHandle = AtomicReference<TorrentHandle?>(null)
    private val windowLock = Any()
    private val bindLock = Any()
    @Volatile private var sessionRunning = false
    @Volatile private var closed = false
    private var physicalBound = false
    private var binder: PhysicalNetworkBinder? = null

    private fun startSession(borrowing: Boolean, rollingUsb: Boolean) = synchronized(bindLock) {
        check(!closed)
        if (!borrowing) {
            sessionManager.addListener(PlaybackDisk)
            sessionManager.start()
            applyResourceCaps(rollingUsb)
            org.tvtorrentplayer.tv.download.RollingBufferNetwork.configure(sessionManager)
        }
        sessionRunning = true
        if (!borrowing) {
            binder = PhysicalNetworkBinder(appContext, ::applyPhysical).also { it.start() }
            (appContext as? TvApplication)?.localLibrary?.prioritizePlayback()
        }
    }

    private fun applyResourceCaps(rollingUsb: Boolean) {
        sessionManager.maxActiveDownloads(PlaybackTuning.MAX_ACTIVE_TORRENTS)

        sessionManager.maxActiveSeeds(1)
        sessionManager.maxConnections(PlaybackTuning.MAX_PEER_CONNECTIONS)
        val pack = SettingsPack()
        if (rollingUsb) {

            pack.setInteger(settings_pack.int_types.file_pool_size.swigValue(), 4)
            pack.setBoolean(settings_pack.bool_types.close_redundant_connections.swigValue(), false)
            pack.setInteger(settings_pack.int_types.min_reconnect_time.swigValue(), 5)
        }
        pack.activeDownloads(PlaybackTuning.MAX_ACTIVE_TORRENTS)
        pack.activeSeeds(1)
        pack.connectionsLimit(PlaybackTuning.MAX_PEER_CONNECTIONS)
        pack.maxQueuedDiskBytes(PlaybackTuning.TORRENT_CACHE_MB * 1024 * 1024)

        pack.listenInterfaces("0.0.0.0:6881")
        pack.setEnableDht(true)
        pack.setEnableLsd(true)

        disableUtp(pack)
        sessionManager.applySettings(pack)
        diagnostic { Log.i(TAG, "session listen=${pack.listenInterfaces()} dht=${pack.isEnableDht}") }
    }

    private fun applyPhysical(bind: PhysicalBind) {
        synchronized(bindLock) {
            if (!sessionRunning) return

            if (!bind.bound && !physicalBound) return
            val pack = SettingsPack()
            pack.setString(
                settings_pack.string_types.outgoing_interfaces.swigValue(),
                bind.outgoingInterfaces,
            )
            pack.listenInterfaces(bind.listenInterfaces)
            disableUtp(pack)
            try {
                sessionManager.applySettings(pack)
            } catch (e: Exception) {
                diagnostic { Log.w(TAG, "torrent bind failed ${e.javaClass.simpleName}") }
                return
            }
            physicalBound = bind.bound
            diagnostic { Log.i(TAG, "torrent bind bound=${bind.bound} listen=${bind.listenInterfaces}") }
        }
    }

    fun restoreBackgroundRates() {
        (appContext as? TvApplication)?.localLibrary?.restoreBackgroundRates()
    }

    fun hasActiveTorrent(): Boolean = activeHandle.get() != null

    suspend fun addMagnet(
        magnetUri: String,
        torrentBase64: String? = null,
        fileIndex: Int = -1,
        download: LibraryPlayback? = null,
        startByte: (Long, Int) -> Long = { _, _ -> 0L },
    ): TorrentPlaySession =
        withContext(Dispatchers.IO) {
            if (hasActiveTorrent()) {
                throw IllegalStateException("Another playback torrent is already active")
            }

            val existingHandle = download?.handle
            val root = if (existingHandle == null) StorageGuard.playbackRoot(appContext) else null
            val usb = root != null && root != appContext.filesDir
            val original = when {
                existingHandle != null -> null
                !torrentBase64.isNullOrBlank() -> TorrentInfo(Base64.decode(torrentBase64, Base64.DEFAULT))
                else -> {
                    val hash = InfoHashHex.fromMagnet(magnetUri)
                    val reader = SeriesMetadataReader(appContext)
                    val metadata = runCatching {
                        if (usb) reader.read(magnetUri) else hash?.let(reader::cached)
                    }.getOrNull()
                    metadata?.takeIf { hash == null || it.infoHash.equals(hash, true) }?.let { TorrentInfo(it.torrentBytes) }
                }
            }
            val knownChain = original?.let { playChain(it, fileIndex) }

            val dest = download?.saveDir ?: claimEmptyCache(requireNotNull(root))
            val usbPlan = if (usb) {
                if (original == null || knownChain == null) throw MissingTorrentMetadata()
                val v2 = original.swig().v2()
                val layout = DeviceVolumes.partBytes(
                    appContext, requireNotNull(root), knownChain.maxOf { it.size }, original.totalSize(), v2,
                )
                UsbStreamPlan.create(
                    knownChain.sumOf { it.size }, (appContext as TvApplication).localLibrary.unreserved(root),
                    layout, v2, original.pieceLength(), original.totalSize(),
                )
            } else null
            val partBytes = usbPlan?.partBytes ?: download?.partBytes ?: 0L
            val usbAhead = usbPlan?.windowAhead ?: 0L
            startSession(existingHandle != null, rollingUsb = usbAhead > 0L)
            diagnostic { Log.i(TAG, "media storage=${if (existingHandle != null) "saved" else if (usb) "usb" else "tv"} partBytes=$partBytes") }
            withTimeout(PlaybackTuning.METADATA_TIMEOUT_MS) {
                if (existingHandle != null) {
                    check(existingHandle.isValid)
                } else if (original != null) {

                    val selected = requireNotNull(knownChain).map { it.index }
                    TorrentSelection.add(
                        sessionManager, TorrentParts.onDisk(original, partBytes), dest,
                        TorrentParts.priorities(original, selected, partBytes), TorrentFlags.SEQUENTIAL_DOWNLOAD,
                    )
                } else {
                    sessionManager.download(magnetUri, dest, TorrentFlags.SEQUENTIAL_DOWNLOAD)
                }
                val handle = existingHandle ?: awaitTorrentHandle()

                if (existingHandle == null) activeHandle.set(handle)
                handle.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
                val info = download?.original ?: original ?: waitForMetadata(handle).let { live ->
                    if (partBytes > 0L) TorrentInfo(live.bencode()) else live
                }
                val chain = knownChain ?: playChain(info, download?.index ?: fileIndex)
                diagnostic {
                    Log.i(
                        TAG,
                        "play chain n=${chain.size} bytes=${chain.sumOf { it.size }} head=${chain.first().path}",
                    )
                }
                val session = TorrentPlaySession(handle, info, chain.first(), dest, chain, partBytes, download)
                if (original == null) {
                    TorrentSelection.update(handle, TorrentParts.priorities(info, session.selection.indexes, partBytes))
                }
                session.onRemovableStorage = usb || runCatching {
                    android.os.Environment.isExternalStorageRemovable(dest)
                }.getOrDefault(false)
                if (download?.partial == true) {
                    session.prefetchAheadBytes = PlaybackDownload.aheadBytes(download.storeBytes)
                }
                applyCachePlan(session, session.playbackLength(), usbAhead)
                if (!session.keepWholeFile && usbAhead == 0L) {
                    session.aheadBytes = PlaybackWindow.fitAhead(session.aheadBytes, info.pieceLength())
                }
                diagnostic { Log.i(TAG, "stream ahead bytes=${session.aheadBytes} whole=${session.keepWholeFile} kept=${session.keepDownload}") }

                applyPlaybackWindow(session, startByte(session.playbackLength(), chain.size))
                session
            }
        }

    private fun playChain(info: TorrentInfo, fileIndex: Int): List<SelectedTorrentFile> {
        val picked = selectPlayFile(info, fileIndex) ?: throw IllegalStateException("No playable video file in torrent")
        val listing = info.files()
        val all = (0 until listing.numFiles()).map { index ->
            SelectedTorrentFile(index, listing.filePath(index), listing.fileSize(index))
        }
        return DvdTitleChain.expand(picked, all)
    }

    private fun selectPlayFile(info: TorrentInfo, fileIndex: Int): SelectedTorrentFile? {
        if (fileIndex >= 0) {
            val files = info.files()
            if (fileIndex < files.numFiles()) {
                return SelectedTorrentFile(fileIndex, files.filePath(fileIndex), files.fileSize(fileIndex))
            }
        }
        return TorrentFileSelector.selectLargestVideo(info)
    }

    private suspend fun awaitTorrentHandle(): TorrentHandle {
        repeat(150) {
            val handles = sessionManager.torrentHandles
            if (handles.isNotEmpty()) return handles[0]
            delay(200)
        }
        throw IllegalStateException("Timed out waiting for torrent handle")
    }

    private suspend fun waitForMetadata(handle: TorrentHandle): TorrentInfo {
        var ticks = 0
        while (handle.isValid) {
            handle.torrentFile()?.let { return it }
            delay(1000)
            ticks++
            if (ticks % 5 == 0) {
                val st = handle.status()
                diagnostic {
                    Log.i(
                        TAG,
                        "metadata wait peers=${st.numPeers()} seeds=${st.numSeeds()} state=${st.state()} rate=${st.downloadRate()}",
                    )
                }
            }
        }
        throw IllegalStateException("Download stopped before metadata arrived")
    }

    private fun chainSlices(session: TorrentPlaySession): List<PlaybackChain.Slice> {
        val chain = session.playChain.ifEmpty { listOf(session.selectedFile) }
        val files = session.torrentInfo.files()
        return PlaybackChain.build(chain) { index -> files.fileOffset(index) }
    }

    private fun pieceAt(session: TorrentPlaySession, logicalByte: Long): Int {
        val located = PlaybackChain.locate(chainSlices(session), logicalByte) ?: return 0
        return session.torrentInfo.mapFile(located.slice.index, located.offsetInFile, 1).piece()
    }

    private fun applyPlaybackWindow(session: TorrentPlaySession, byteOffset: Long) {
        synchronized(windowLock) {
            if (!sessionRunning || !session.handle.isValid) return
            applyPlaybackWindowBody(session, byteOffset)
        }
    }

    private fun applyPlaybackWindowBody(
        session: TorrentPlaySession,
        byteOffset: Long,
        subtitle: Int? = session.selection.subtitle,
    ) {
        val handle = session.handle
        val info = session.torrentInfo
        val saved = session.download?.files.orEmpty()
        val extended = saved !== session.selection.saved
        if (extended || subtitle != session.selection.subtitle) {
            val selection = DownloadSelection(saved, session.selection.playing, subtitle)
            TorrentSelection.update(handle, TorrentParts.priorities(info, selection.indexes, session.partBytes))
            session.selection = selection
        }
        val slices = chainSlices(session)
        val pieceLength = info.pieceLength()
        val logicalSize = PlaybackChain.logicalSize(slices)
        if (logicalSize <= 0L || pieceLength <= 0) return
        val playByte = byteOffset.coerceIn(0L, logicalSize - 1)
        session.playbackByte = playByte
        val (ahead, behind) = windowSpan(session, logicalSize)
        val edge = PlaybackTuning.STREAM_EDGE_BYTES
        val wanted = PlaybackChain.wantedPieces(
            playByte,
            slices,
            pieceLength,
            aheadBytes = ahead,
            keepBehindBytes = behind,
            edgeBytes = edge,
        )

        val priorities = session.selection.priorities(info)
        val center = pieceAt(session, playByte)

        fun atEdge(piece: Int) = PlaybackChain.isEdgePiece(piece, slices, pieceLength, edge)
        val lead = PlaybackChain.nextFileLeadPieces(playByte, slices, pieceLength, ahead).toSet()
        val nextTail = PlaybackChain.nextFileTailPieces(playByte, slices, pieceLength, ahead, edge).toSet()

        val indexPiece = pieceAt(session, logicalSize - 1)
        val headerPiece = pieceAt(session, 0L)
        val snapshot = session.refreshStatus()
        val bits = snapshot.pieces()
        fun present(piece: Int) = piece in 0 until bits.size() && bits.getBit(piece)
        val headHave = center !in session.evictedPieces && present(center)
        val urgentLead = PlaybackSeekPriority.urgentLead(pieceLength)
        val urgent = PlaybackSeekPriority.urgentPieces(center, info.numPieces(), urgentLead).toSet()
        val opening = session.mediaReadByte == 0L

        session.waitingPiece = when {
            !headHave -> center
            opening && !present(headerPiece) -> headerPiece
            else -> -1
        }
        val active = if (!session.urgentOnly) {
            wanted
        } else {
            (wanted.filter { piece -> piece in urgent || piece == center - 1 || atEdge(piece) } + lead + nextTail)
                .distinct()
                .toIntArray()
        }
        for (piece in active) {
            if (piece !in priorities.indices) continue
            val aheadCount = piece - center
            val rank = when {
                piece in lead -> PlaybackPieceOrder.rankAhead(1)
                piece in nextTail -> PlaybackPieceOrder.RANK_FILE_EDGE
                aheadCount in 0..8 -> PlaybackPieceOrder.rankAhead(aheadCount)
                atEdge(piece) -> PlaybackPieceOrder.RANK_FILE_EDGE
                else -> PlaybackPieceOrder.RANK_REST_OF_WINDOW
            }
            priorities[piece] = priorityForRank(rank)
        }

        handle.clearPieceDeadlines()
        handle.prioritizePieces(priorities)
        for (piece in active) {
            val aheadCount = piece - center
            val initial = if (opening) PlaybackPieceOrder.openingDeadlineMs(piece, headerPiece, indexPiece, center) else null
            val deadline = initial ?: when {
                piece in lead -> PlaybackPieceOrder.deadlineMs(1, false)
                piece in nextTail -> PlaybackPieceOrder.EDGE_DEADLINE_MS
                aheadCount > urgentLead && piece != indexPiece -> null
                else -> PlaybackPieceOrder.deadlineMs(aheadCount, piece == headerPiece || piece == indexPiece)
            } ?: continue
            handle.setPieceDeadline(piece, deadline)
        }
        val state = snapshot.state()
        if ((state == TorrentStatus.State.FINISHED || state == TorrentStatus.State.SEEDING) &&
            (extended || active.any { !present(it) })) {
            diagnostic { Log.i(TAG, "Resuming download after $state at byte=$playByte") }
            handle.resume()
            handle.forceReannounce()
        }
        diagnostic {
            Log.i(
                TAG,
                "playback window byte=$playByte piece=$center chain=${slices.size} ahead=${session.aheadBytes} whole=${session.keepWholeFile} urgent=${session.urgentOnly} pieces=${active.size}",
            )
        }
        if (!session.keepWholeFile && !snapshot.checking() && session.onRemovableStorage) {
            check(!session.keepDownload && session.partBytes > 0L)
            val removed = UsbPartEviction.evict(
                session.saveDir, slices, session.partBytes, pieceLength, wanted, session.evictedPieces,
            ) { session.disk.beforeEviction() }
            if (removed > 0) diagnostic { Log.i(TAG, "Recycled USB parts=$removed") }
        } else if (!session.keepWholeFile && !snapshot.checking()) {
            val drop = PlaybackChain.outsideWindow(slices, pieceLength, wanted)
            var droppedAny = false
            for (slice in slices) {
                val mine = drop.filter { piece ->
                    PlaybackWindow.fileRange(piece, slice.torrentOffset, slice.size, pieceLength) != null
                }.toIntArray()
                val have = mine.filter { present(it) && it !in session.evictedPieces }.toIntArray()
                if (have.isEmpty()) continue
                if (!droppedAny) {
                    if (!session.disk.beforeEviction()) return
                    droppedAny = true
                }
                val dataFile = File(session.saveDir, slice.path)
                PlayedPieceEvictor.evict(
                    dataFile,
                    have,
                    session.evictedPieces,
                    slice.torrentOffset,
                    slice.size,
                    pieceLength,
                )
            }
            if (droppedAny) {
                diagnostic { Log.i(TAG, "Dropped ${session.evictedPieces.size} played pieces across ${slices.size} files") }
            }
        }
        if (session.claimEvictedRecheck(center)) {
            diagnostic { Log.i(TAG, "Seek landed in a dropped piece $center, rechecking") }
        }
    }

    fun elevateSubtitleFile(session: TorrentPlaySession, fileIndex: Int) = synchronized(windowLock) {
        if (!sessionRunning || !session.handle.isValid || fileIndex in session.selection.playing) return
        val handle = session.handle
        val info = session.torrentInfo
        applyPlaybackWindowBody(session, session.playbackByte, fileIndex)
        val files = info.files()
        val subSize = files.fileSize(fileIndex)
        val subOffset = files.fileOffset(fileIndex)
        val pieceLength = info.pieceLength()
        if (pieceLength > 0 && subSize > 0) {
            val firstPiece = (subOffset / pieceLength).toInt()
            val lastPiece = ((subOffset + subSize - 1) / pieceLength).toInt()
            for (piece in firstPiece..lastPiece) {
                handle.piecePriority(piece, Priority.SEVEN)
            }
            handle.setPieceDeadline(firstPiece, 0)
        }
        diagnostic { Log.d(TAG, "Subtitle priority updated") }
    }

    fun playbackCoverage(session: TorrentPlaySession, status: TorrentStatus): PlaybackCoverage? {
        val bits = status.pieces()
        val count = bits.size()
        if (count == 0) return null
        val holes = session.evictedPieces
        val hasHoles = holes.isNotEmpty()
        return PlaybackCoverage.measure(chainSlices(session), session.torrentInfo.pieceLength(), session.mediaReadByte) {
            it in 0 until count && (!hasHoles || it !in holes) && bits.getBit(it)
        }
    }

    fun contiguousHaveFrom(
        session: TorrentPlaySession,
        fromByte: Long,
        pieces: com.frostwire.jlibtorrent.PieceIndexBitfield,
        maxBytes: Long = Long.MAX_VALUE,
    ): Long {
        val slices = chainSlices(session)
        val info = session.torrentInfo
        val pieceLength = info.pieceLength()
        val size = PlaybackChain.logicalSize(slices)
        if (pieceLength <= 0 || size <= 0L) return 0L
        var byte = fromByte.coerceIn(0L, size)
        var total = 0L
        for (slice in slices) {
            val sliceEnd = slice.logicalStart + slice.size
            if (byte >= sliceEnd || slice.size <= 0L) continue
            var cursor = (byte - slice.logicalStart).coerceAtLeast(0L)
            while (cursor < slice.size) {
                val piece = ((slice.torrentOffset + cursor) / pieceLength).toInt()
                if (piece in session.evictedPieces || piece < 0 || piece >= pieces.size() || !pieces.getBit(piece)) return total
                val end = minOf(slice.size, (piece + 1L) * pieceLength - slice.torrentOffset)
                if (end <= cursor) return total
                total += end - cursor
                if (total >= maxBytes) return maxBytes
                cursor = end
            }
            byte = sliceEnd
        }
        return total
    }

    fun restartAtStart(session: TorrentPlaySession) {
        synchronized(windowLock) {
            session.mediaReadByte = 0L
            session.ignoreReadPast = PlaybackWindowAnchor.RESTART_READ_GATE_BYTES
            session.playbackByte = 0L
            session.waitingPiece = -1
            applyPlaybackWindowBody(session, 0L)
        }
    }

    fun hintSeek(session: TorrentPlaySession, approximateByte: Long) {
        synchronized(windowLock) {
            if (!sessionRunning || session.seekLockByte != approximateByte || !session.handle.isValid) return
            val piece = pieceAt(session, approximateByte)
            if (piece !in session.evictedPieces && !session.handle.havePiece(piece)) {
                session.handle.setPieceDeadline(piece, PlaybackPieceOrder.EDGE_DEADLINE_MS)
            }
        }
    }

    fun reprioritizeAroundByteOffset(
        session: TorrentPlaySession,
        byteOffset: Long,
        explicitSeek: Boolean = false,
    ) {
        synchronized(windowLock) {
            if (!sessionRunning || !session.handle.isValid) return
            if (explicitSeek) session.ignoreReadPast = -1L
            val requested = PlaybackSeekPriority.requestedByte(
                byteOffset,
                session.ignoreReadPast,
                explicitSeek,
            )
            val move = PlaybackSeekPriority.shouldRetarget(
                session.playbackByte,
                requested,
                explicitSeek,
            )

            val selectionChanged = session.download?.files.orEmpty() !== session.selection.saved
            if (!move && !session.takeReplan() && !selectionChanged) {
                val waiting = session.waitingPiece
                if (waiting >= 0 && waiting !in session.evictedPieces && session.handle.havePiece(waiting)) {
                    applyPlaybackWindowBody(session, session.playbackByte)
                } else if (requested != session.playbackByte) {
                    val piece = pieceAt(session, requested)
                    if (piece !in session.evictedPieces) {
                        session.handle.setPieceDeadline(piece, 0)
                    }
                }
                return
            }
            applyPlaybackWindowBody(session, requested)
        }
    }

    fun shutdown(deleteData: Boolean) {
        val stopSession = synchronized(bindLock) {
            if (closed) return
            closed = true
            sessionRunning = false
            binder != null
        }
        binder?.stop()
        synchronized(bindLock) {
            physicalBound = false
        }
        if (stopSession) {
            val handle = activeHandle.getAndSet(null)
            if (handle != null && handle.isValid) {
                if (deleteData) {
                    sessionManager.remove(handle, session_handle.delete_files)
                } else {
                    sessionManager.remove(handle)
                }
            }
            try {
                sessionManager.stop()
            } finally {
                restoreBackgroundRates()
            }
        }
        if (deleteData) wipeCache()
    }

    fun clearActiveReference() {
        activeHandle.set(null)
    }

    private fun disableUtp(pack: SettingsPack) {
        pack.setBoolean(settings_pack.bool_types.enable_outgoing_utp.swigValue(), false)
        pack.setBoolean(settings_pack.bool_types.enable_incoming_utp.swigValue(), false)
    }

    private fun applyCachePlan(session: TorrentPlaySession, fileSize: Long, usbAhead: Long) {
        if (usbAhead > 0L) {
            session.keepWholeFile = false
            session.aheadBytes = usbAhead
            return
        }
        if (session.cappedDownload) {

            session.keepWholeFile = false
            session.aheadBytes = session.prefetchAheadBytes
            return
        }

        if (session.keepDownload || session.onRemovableStorage) {
            session.keepWholeFile = true
            session.aheadBytes = fileSize
            return
        }
        val root = session.saveDir.parentFile ?: appContext.filesDir
        val available = (appContext as? TvApplication)?.localLibrary?.unreserved(root) ?: StatFs(root.path).availableBytes
        session.keepWholeFile = StorageGuard.keepsWholeFile(fileSize, available)
        if (StorageGuard.isTooLargeForTv(fileSize, available)) {
            throw java.io.IOException("Not enough storage for playback")
        }
        session.aheadBytes = if (session.keepWholeFile) fileSize else StorageGuard.aheadBytes(fileSize, available)
    }

    private fun priorityForRank(rank: Int): Priority = when (rank) {
        7 -> Priority.SEVEN
        6 -> Priority.SIX
        5 -> Priority.FIVE
        4 -> Priority.FOUR
        3 -> Priority.THREE
        else -> Priority.TWO
    }

    private fun windowSpan(session: TorrentPlaySession, fileSize: Long): Pair<Long, Long> {
        if (session.keepWholeFile) return fileSize to fileSize
        val extra = PlaybackReadBudget.historyExtra(session.aheadBytes)
        return session.aheadBytes - extra to PlaybackTuning.STREAM_KEEP_BEHIND_BYTES + extra
    }

    private fun claimEmptyCache(root: File): File = synchronized(cacheLock) {
        check(!closed)
        val dir = StorageGuard.playbackDirectory(root)
        cacheEpoch[dir] = (cacheEpoch[dir] ?: 0) + 1
        if ((dir.exists() && !dir.deleteRecursively()) || (!dir.mkdirs() && !dir.isDirectory)) {
            if (root != appContext.filesDir) throw UsbPlaybackFailure.Unavailable()
            throw java.io.IOException("Cannot create playback directory")
        }
        cacheDir = dir
        dir
    }

    private fun wipeCache() {
        val dir = cacheDir ?: return
        val epoch = synchronized(cacheLock) { cacheEpoch[dir] }
        thread(name = "tvtp-cache-wipe", isDaemon = true) {
            synchronized(cacheLock) {
                if (epoch != cacheEpoch[dir]) {
                    diagnostic { Log.i(TAG, "cache wipe skipped epoch=$epoch current=${cacheEpoch[dir]}") }
                    return@synchronized
                }
                var left = emptyList<File>()
                var attempt = 0
                while (attempt < 20) {
                    attempt++
                    if (dir.exists()) dir.deleteRecursively()
                    dir.mkdirs()
                    left = dir.listFiles().orEmpty().toList()
                    if (left.isEmpty()) break
                    Thread.sleep(300)
                }
                diagnostic { Log.i(TAG, "cache wipe attempts=$attempt left=${left.size} path=${dir.absolutePath}") }
                if (left.isNotEmpty()) {
                    diagnostic { Log.w(TAG, "cache still present: ${left.joinToString { it.name }}") }
                }
            }
        }
    }

    companion object {
        private const val TAG = "TorrentEngine"

        fun cleanAbandonedCache(context: Context) {
            val roots = listOfNotNull(context.filesDir, DeviceVolumes.usbRoot(context))
            synchronized(cacheLock) {
                for (root in roots) {
                    val dir = StorageGuard.playbackDirectory(root)
                    if (dir !in cacheEpoch) dir.deleteRecursively()
                }
                File(context.cacheDir, "torrent").deleteRecursively()
            }
        }

        private val cacheLock = Any()
        private val cacheEpoch = mutableMapOf<File, Int>()
    }
}

data class TorrentPlaySession(
    val handle: TorrentHandle,
    val torrentInfo: TorrentInfo,
    val selectedFile: SelectedTorrentFile,
    val saveDir: File,
    val playChain: List<SelectedTorrentFile> = listOf(selectedFile),
    val partBytes: Long = 0L,
    val download: LibraryPlayback? = null,
) {
    internal val disk = PlaybackDisk(handle)
    @Volatile internal var selection = DownloadSelection(download?.files.orEmpty(), playChain.mapTo(mutableSetOf()) { it.index })

    fun playbackLength(): Long {
        val sum = playChain.sumOf { it.size.coerceAtLeast(0L) }
        return if (sum > 0L) sum else selectedFile.size.coerceAtLeast(0L)
    }

    @Volatile var publishedStatus: TorrentStatus? = null

    @Volatile var playbackByte: Long = 0L
    @Volatile var slowReadAtMs: Long = -1L

    @Volatile var mediaReadByte: Long = 0L

    @Volatile var ignoreReadPast: Long = -1L

    @Volatile var seekLockByte: Long = -1L

    fun noteMediaRead(logical: Long) {
        val lock = seekLockByte
        if (lock >= 0L) {
            if (!PlaybackSeekPriority.readMatchesSeek(logical, lock)) return
            seekLockByte = -1L
        }
        val gate = ignoreReadPast
        if (gate >= 0L) {
            if (logical > gate) return
            ignoreReadPast = -1L
        }
        if (logical > mediaReadByte) mediaReadByte = logical
    }
    @Volatile internal var waitingPiece: Int = -1
    val urgentOnly: Boolean get() = waitingPiece >= 0
    var keepWholeFile: Boolean = false
    var onRemovableStorage: Boolean = false
    var aheadBytes: Long = PlaybackTuning.STREAM_AHEAD_BYTES

    val keepDownload: Boolean get() = download != null

    val cappedDownload: Boolean get() = download?.partial == true

    var prefetchAheadBytes: Long = 0L
    private val recheck = WindowRecheck()
    val evictedPieces: MutableSet<Int> get() = recheck.holes
    val pictureReads: PictureReadGate = PictureReadGate()

    @Volatile var onPictureRead: ((Long, Int) -> Unit)? = null

    fun refreshStatus(): TorrentStatus = synchronized(recheck) {
        val snapshot = handle.status(TorrentHandle.QUERY_PIECES)
        publishedStatus = snapshot
        recheck.observed(snapshot.checking()) { piece ->
            val bits = snapshot.pieces()
            piece in 0 until bits.size() && bits.getBit(piece)
        }
        snapshot
    }

    fun takeReplan(): Boolean = synchronized(recheck) { recheck.takeReplan() }

    fun claimEvictedRecheck(piece: Int): Boolean = synchronized(recheck) {
        if (!recheck.begin(piece)) return false
        publishedStatus = null
        disk.invalidate()
        handle.forceRecheck()
        refreshStatus()
        true
    }
}
