package org.tvtorrentplayer.tv.download

import org.tvtorrentplayer.tv.diagnostic
import android.content.Context
import android.util.Log
import com.frostwire.jlibtorrent.Priority
import com.frostwire.jlibtorrent.SessionManager
import com.frostwire.jlibtorrent.SettingsPack
import com.frostwire.jlibtorrent.TorrentFlags
import com.frostwire.jlibtorrent.TorrentHandle
import com.frostwire.jlibtorrent.TorrentInfo
import com.frostwire.jlibtorrent.swig.settings_pack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.tvtorrentplayer.tv.playback.DvdTitleChain
import org.tvtorrentplayer.tv.playback.PlaybackDisk
import org.tvtorrentplayer.tv.playback.SelectedTorrentFile
import org.tvtorrentplayer.tv.playback.TorrentFileSelector
import org.tvtorrentplayer.tv.series.TorrentFileMeta
import org.tvtorrentplayer.tv.vpn.PhysicalBind
import org.tvtorrentplayer.tv.vpn.PhysicalNetworkBinder
import java.io.File
import kotlin.concurrent.thread

class LocalSeedLibrary(context: Context, private val scope: kotlinx.coroutines.CoroutineScope) {
    private val appContext = context.applicationContext
    private val catalogFile = File(appContext.filesDir, "local-library.json")
    private val primaryShared by lazy {
        appContext.getExternalFilesDir(null)?.takeIf {
            runCatching { android.os.Environment.isExternalStorageEmulated(it) }.getOrDefault(false)
        }
    }

    internal fun onTv(path: File) = LegacyDownloads.onTv(path, appContext.filesDir, primaryShared)

    fun needsLinks() = entries.any { it.releaseUrl.isBlank() }

    fun linkHistory(history: List<Pair<String, String?>>) = synchronized(lock) {
        val updated = LegacyDownloads.link(entries, history)
        if (entries != updated) {
            entries = updated
            writeCatalog()
        }
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private class Pool(val session: SessionManager, val network: PhysicalNetworkBinder)
    private val pools = mutableMapOf<Int, Pool>()
    private val owners = mutableMapOf<LibraryKey, SessionManager>()
    private val inPlayer = mutableSetOf<LibraryKey>()
    @Volatile private var entries: List<LibraryEntry> = readCatalog()
    private val resumes = LibraryResume(File(appContext.noBackupFilesDir, "torrent-resume"), scope) { key ->
        entries.firstOrNull { it.key == key }
    }
    @Volatile private var timedOut = false
    private val live = java.util.concurrent.ConcurrentHashMap<LibraryKey, TorrentHandle>()
    private val throttled = mutableSetOf<LibraryKey>()
    private val failed = java.util.concurrent.ConcurrentHashMap.newKeySet<LibraryKey>()
    private val retiring = mutableMapOf<LibraryKey, TorrentHandle>()
    @Volatile private var streamActive = false

    internal fun catalog(): List<LibraryEntry> = entries

    internal fun busyForUpdate(): Boolean = synchronized(lock) {
        if (inPlayer.isNotEmpty() || retiring.isNotEmpty() || streamActive) return@synchronized true
        if (timedOut) return@synchronized false
        entries.any { entry ->
            if (entry.key in failed || entry.deletionPending) return@any false
            val handle = live[entry.key]?.takeIf { it.isValid } ?: return@any true
            val status = handle.status()
            status.checking() || status.uploadPayloadRate() > 0 || status.downloadPayloadRate() > 0 ||
                (!status.isFinished && status.errorCode().value() == 0 &&
                    !status.flags().and_(TorrentFlags.PAUSED).nonZero())
        }
    }

    fun savedMagnet(url: String): String? =
        entries.firstOrNull { it.matchesRelease(url) }?.magnet

    fun hasAllocation(url: String, index: Int): Boolean =
        entries.any { !it.deletionPending && it.matchesRelease(url) && it.selected(index) != null && File(it.savePath).isDirectory }

    fun entryWithMetadata(hash: String): LibraryEntry? = entries.forHash(hash).firstOrNull { File(it.torrentPath).isFile }

    fun savedIndexes(hash: String) = entries.savedIndexes(hash)

    fun forPlayback(hash: String, index: Int) = entries.forPlayback(hash, index)

    internal fun allocation(hash: String, volume: File): LibraryEntry? {
        val tv = onTv(volume)
        return entries.forHash(hash).firstOrNull { it.root == volume || (tv && onTv(File(it.savePath))) }
    }

    fun savedHash(url: String) = entries.firstOrNull { it.matchesRelease(url) }?.infoHash

    fun unreserved(root: File): Long {
        val free = DeviceVolumes.freeBytes(root)
        val snapshot = entries
        val path = File(root, "library").absolutePath + File.separator
        val internal = onTv(root)
        val owed = snapshot.filter {
            it.savePath.startsWith(path) || (internal && onTv(File(it.savePath)))
        }.sumOf { entry ->
            entry.files.sumOf { f ->
                val used = TorrentParts.paths(File(entry.savePath), f).sumOf { path ->
                    runCatching { android.system.Os.stat(path.absolutePath).st_blocks * 512L }.getOrDefault(0L)
                }
                DownloadBudget.outstanding(f.sizeBytes, f.storeBytes, used)
            }
        }
        return (free - owed).coerceAtLeast(0L)
    }

    internal fun progress(hash: String, meter: TransferMeter): TransferSnapshot? {
        val items = entries.forHash(hash)
        if (items.isEmpty()) return null
        return TransferSnapshot.combine(items.map { progress(it, meter) })
    }

    private fun progress(entry: LibraryEntry, meter: TransferMeter): TransferSnapshot {
        val target = if (onTv(File(entry.savePath))) SaveTarget.TV else SaveTarget.USB
        fun pending(phase: TransferPhase) = TransferSnapshot.pending(entry.infoHash, target, entry.files.map { it.index }, phase)
        if (!File(entry.savePath).isDirectory) return pending(TransferPhase.MISSING)
        if (entry.deletionPending) return pending(TransferPhase.DELETE_PENDING)
        if (entry.key in failed) return pending(TransferPhase.FAILED)
        if (timedOut) return pending(TransferPhase.PAUSED)
        val h = live[entry.key]?.takeIf { it.isValid } ?: return pending(TransferPhase.PREPARING)
        val state = h.status()
        val flags = state.flags()
        val phase = when {
            state.errorCode().value() != 0 -> TransferPhase.FAILED
            state.checking() -> TransferPhase.CHECKING
            !flags.and_(TorrentFlags.PAUSED).nonZero() -> null
            flags.and_(TorrentFlags.AUTO_MANAGED).nonZero() -> TransferPhase.QUEUED
            else -> TransferPhase.PAUSED
        }
        val progress = if (state.checking()) longArrayOf() else h.fileProgress(TorrentHandle.PIECE_GRANULARITY)
        val sample = TransferSample(
            bytes = progress,
            pendingWrites = resumes.waiting(entry, h, progress),
            rate = state.downloadPayloadRate().coerceAtLeast(0).toLong(),
            upload = state.uploadPayloadRate().coerceAtLeast(0),
            peers = state.numPeers(),
            finished = state.isFinished,
            overridePhase = phase,
            checked = (state.progressPpm() / 10000).coerceIn(0, 100),
        )
        return meter.measure(entry, target, sample, android.os.SystemClock.elapsedRealtime())
    }

    fun playableLocal(infoHash: String, fileIndex: Int): SavedLocalFile? = synchronized(lock) {
        val entry = forPlayback(infoHash, fileIndex) ?: return null
        val file = entry.selected(fileIndex) ?: return null
        if (isPartial(file) || file.partBytes > 0L) return null
        val h = owners[entry.key]?.let { findHandle(it, entry.key) } ?: return null
        if (!h.isValid) return null
        val status = h.status(true)
        if (status.checking() || status.errorCode().value() != 0) return null
        val progress = h.fileProgress(TorrentHandle.PIECE_GRANULARITY)
        val verified = progress.getOrNull(file.index) ?: return null
        if (file.index in resumes.waiting(entry, h, progress)) return null
        val disk = File(entry.savePath, file.relativePath)
        if (!DownloadBudget.verifiedFile(file.sizeBytes, disk.length(), verified)) return null
        SavedLocalFile(file.index, disk)
    }

    suspend fun playbackHandoff(
        infoHash: String,
        fileIndex: Int,
        cancelled: () -> Boolean,
    ): LibraryPlayback? {
        val hash = infoHash.lowercase()
        val entry = forPlayback(hash, fileIndex) ?: return null
        val key = entry.key
        val file = entry.selected(fileIndex) ?: return null
        val save = File(entry.savePath)
        if (!save.isDirectory || !File(entry.torrentPath).isFile) return null

        val source = runCatching { TorrentInfo(File(entry.torrentPath).readBytes()) }.getOrNull()
            ?.takeIf { it.infoHashV1().toString().equals(hash, true) }

        synchronized(lock) {
            if (cancelled() || entry !in entries) return null
            if (key in retiring) throw java.io.IOException("Download still closing")
            val running = ensureSession(entry.files.any(::isPartial), key) ?: return null
            if (findHandle(running, key) == null) {
                if (source == null || !addToSession(source, save, entry.files)) return null
            }
        }
        repeat(100) {
            synchronized(lock) {
                if (cancelled() || entry !in entries) return null
                val handle = owners[key]?.let { findHandle(it, key) }
                if (handle != null && handle.isValid) {
                    handle.queuePositionTop()
                    handle.unsetFlags(TorrentFlags.AUTO_MANAGED)
                    handle.resume()
                    inPlayer.add(key)
                    if (throttled.remove(key)) handle.setDownloadLimit(0)
                    prioritizePlayback()
                    return LibraryPlayback(save, isPartial(file), file.storeBytes, file.index, handle, file.partBytes, source)
                }
            }
            kotlinx.coroutines.delay(50)
        }
        throw java.io.IOException("Saved download is not ready")
    }

    fun reattach(infoHash: String, fileIndex: Int, playByte: Long) {
        val hash = infoHash.lowercase()
        synchronized(lock) {
            val key = inPlayer.firstOrNull { it.hash == hash } ?: return
            val entry = entries.firstOrNull { it.key == key } ?: return
            inPlayer.remove(key)
            streamActive = false
            restoreBackgroundRatesLocked()
            val updatedFiles = slideResume(entry.files, fileIndex, playByte)
            val updated = entry.copy(files = updatedFiles)
            entries = entries.filterNot { it.key == key } + updated
            writeCatalog()
            val bytes = File(updated.torrentPath)
            if (!bytes.isFile) {
                resumes.detach(key)
                owners.remove(key)?.let { active -> live.remove(key)?.takeIf { it.isValid }?.let { active.remove(it) } }
                releaseUnusedPools()
                if (inPlayer.isEmpty() && live.isEmpty()) {
                    stopSession()
                    LibraryService.dismiss(appContext)
                }
                return
            }
            val info = try {
                TorrentInfo(bytes.readBytes())
            } catch (_: Exception) {
                return
            }
            val handle = owners[key]?.let { findHandle(it, key) }
            if (handle != null && handle.isValid) {
                handle.setDownloadLimit(0)
                applyPiecePlan(handle, info, updated.files)
                if (updated.files.any(::isPartial)) handle.forceRecheck()
                handle.setFlags(TorrentFlags.AUTO_MANAGED)
                handle.resume()
            } else addToSession(info, File(updated.savePath), updated.files)
        }
    }

    fun prioritizePlayback() = updatePlaybackPriority(true)

    fun restoreBackgroundRates() = updatePlaybackPriority(false)

    private fun updatePlaybackPriority(active: Boolean) {
        streamActive = active
        scope.launch(Dispatchers.IO) {
            synchronized(lock) {
                if (streamActive) {
                    for ((other, handle) in live) limitBackgroundWriter(other, handle)
                } else {
                    restoreBackgroundRatesLocked()
                }
            }
        }
    }

    private fun limitBackgroundWriter(key: LibraryKey, handle: TorrentHandle) {

        if (streamActive && key !in inPlayer && handle.isValid && throttled.add(key)) {
            handle.setDownloadLimit(128 * 1024)
        }
    }

    private fun restoreBackgroundRatesLocked() {
        for (key in throttled) live[key]?.let { if (it.isValid) it.setDownloadLimit(0) }
        throttled.clear()
    }

    fun volumeChanged() {
        synchronized(lock) {
            for (entry in entries) {
                if (!File(entry.savePath).isDirectory && entry.key !in inPlayer) {
                    val active = owners.remove(entry.key) ?: continue
                    findHandle(active, entry.key)?.let { active.remove(it) }
                    live.remove(entry.key)
                    resumes.detach(entry.key)
                    throttled.remove(entry.key)
                }
            }
            releaseUnusedPools()
            if (inPlayer.isEmpty() && entries.none { File(it.savePath).isDirectory }) {
                stopSession()
                LibraryService.dismiss(appContext)
            }
        }
        if (!timedOut) resumeSaved()
    }

    fun pauseBackground() = synchronized(lock) {
        timedOut = true
        if (inPlayer.isEmpty()) stopSession()
    }

    fun resumeIfTimedOut() {
        if (!timedOut) return
        synchronized(lock) {
            if (!timedOut) return
            timedOut = false
        }
        resumeSaved()
    }

    fun enqueue(
        volumeRoot: File,
        magnet: String,
        infoHash: String,
        title: String,
        torrentBytes: ByteArray,
        wanted: List<TorrentFileMeta>,
        storeBytes: Long = 0L,
        resumeByte: Long = 0L,
        preferredFileIndex: Int = -1,
        releaseUrl: String = "",
        partBytes: Long = 0L,
    ): Boolean {
        if (wanted.isEmpty() || infoHash.isBlank() || magnet.isBlank()) return false
        val hash = infoHash.lowercase()
        if (!hash.matches(Regex("[0-9a-f]{40}"))) return false
        val listed = wanted.mapNotNull { file ->
            val relative = safeRelative(file.path) ?: return@mapNotNull null
            LibraryFile(file.index, relative, file.sizeBytes)
        }
        if (listed.isEmpty()) return false
        val info = try {
            TorrentInfo(torrentBytes)
        } catch (e: Exception) {
            diagnostic { Log.w(TAG, "library info ${e.javaClass.simpleName}") }
            return false
        }
        if (!info.infoHashV1().toString().equals(hash, true)) return false
        val home = File(volumeRoot, "library/$hash")
        val save = File(home, "files")
        val key = LibraryKey(hash, save.absolutePath)
        val layout = entries.firstOrNull { it.key == key }?.files?.firstOrNull()?.partBytes ?: partBytes
        if (layout > 0 && (info.swig().v2() || storeBytes != 0L)) return false
        val parts = TorrentParts.starts(info, layout)
        val files = storedFiles(info, listed, storeBytes, resumeByte, preferredFileIndex).map { file ->
            require(file.index in 0 until info.numFiles() && info.files().fileSize(file.index) == file.sizeBytes)
            file.copy(partBytes = layout, firstPart = parts[file.index])
        }
        if (files.isEmpty()) return false
        return synchronized(lock) {
            val source = File(home, "source.torrent")
            val previous = entries.firstOrNull { it.key == key }
            if (key in inPlayer || key in retiring || previous?.deletionPending == true) return false
            val occupied = entries.filterNot { it.key == key }.savedIndexes(hash)
            if (files.any { it.index in occupied }) return false
            if (!save.isDirectory && !save.mkdirs()) return false
            if (!source.isFile) source.writeBytes(torrentBytes)
            val merged = DownloadBudget.merge(previous?.files.orEmpty(), files)
            if (previous != null && merged == previous.files) return true
            val entry = LibraryEntry(
                infoHash = hash,
                magnet = magnet,
                title = title,
                releaseUrl = releaseUrl.ifBlank { previous?.releaseUrl.orEmpty() },
                savePath = (previous?.savePath ?: save.absolutePath),
                torrentPath = (previous?.torrentPath ?: source.absolutePath),
                files = merged,
            )
            val saveDir = File(entry.savePath)
            saveDir.mkdirs()
            if (!addToSession(info, saveDir, entry.files)) {
                false
            } else {
                entries = entries.filterNot { it.key == key } + entry
                writeCatalog()
                LibraryService.keepRunning(appContext)
                val prefix = entry.files.count { isPartial(it) }
                diagnostic { Log.i(TAG, "Library saved, files=${entry.files.size}") }
                true
            }
        }
    }

    private fun retireWriter(key: LibraryKey): Boolean {
        val owner = owners[key]
        val pending = retiring[key]
        val handle = pending ?: owner?.let { findHandle(it, key) }
        if (handle != null && handle.isValid) {
            if (pending == null) {
                handle.unsetFlags(TorrentFlags.AUTO_MANAGED)
                handle.pause()
                checkNotNull(owner).remove(handle)
                retiring[key] = handle
                live.remove(key)
                throttled.remove(key)
            }
            val deadline = android.os.SystemClock.elapsedRealtime() + 10_000
            while (handle.isValid) {
                if (android.os.SystemClock.elapsedRealtime() >= deadline) return false
                Thread.sleep(25)
            }
        }
        owners.remove(key)
        retiring.remove(key)
        resumes.detach(key)
        return true
    }

    internal fun deleteDownload(hash: String, confirmed: Set<Int>): TransferFailure? = synchronized(lock) {
        val items = entries.forHash(hash)
        if (items.isEmpty()) return null
        if (items.savedIndexes(hash) != confirmed || items.any { it.key in inPlayer }) return TransferFailure.FAILED

        if (items.any { !it.deletionPending }) {
            entries = entries.map { if (it.infoHash.equals(hash, true)) it.copy(deletionPending = true) else it }

            runCatching { writeCatalog() }.onFailure { diagnostic { Log.w(TAG, "Cannot persist pending removal") } }
        }
        var error: TransferFailure? = null
        for (entry in entries.forHash(hash)) {
            val problem = if (!onTv(File(entry.savePath)) && entry.root?.isDirectory != true) {
                retireWriter(entry.key)
                finishRemoval()
                TransferFailure.USB_MISSING
            } else deleteFiles(entry, confirmed)
            if (problem != null) error = problem
        }
        error
    }

    fun deleteScope(infoHash: String, fileIndexes: List<Int>): TransferFailure? = synchronized(lock) {
        val drop = fileIndexes.toSet()
        val affected = entries.forHash(infoHash).filter { it.files.any { file -> file.index in drop } }
        if (affected.isEmpty()) return TransferFailure.EMPTY
        val saved = entries.savedIndexes(infoHash)
        if (drop.containsAll(saved)) return deleteDownload(infoHash, saved)
        if (affected.any { it.key in inPlayer }) return TransferFailure.FAILED
        if (affected.any { !onTv(File(it.savePath)) && it.root?.isDirectory != true }) return TransferFailure.USB_MISSING
        for (entry in affected) deleteFiles(entry, drop)?.let { return it }
        null
    }

    private fun deleteFiles(entry: LibraryEntry, drop: Set<Int>): TransferFailure? {
        val key = entry.key
        val hash = entry.infoHash
        val kept = entry.files.filterNot { it.index in drop }
        val dir = File(entry.savePath)
        try {
            if (!retireWriter(key)) {
                failed.add(key)
                return TransferFailure.FAILED
            }
            resumes.forget(entry)
            if (!LibraryDeletion.remove(entry, drop)) {
                failed.add(key)
                return TransferFailure.FAILED
            }
            val updated = if (kept.isEmpty()) entries - entry
                else entries.map { if (it === entry) it.copy(files = kept) else it }
            writeCatalog(updated)
            entries = updated
            failed.remove(key)
            if (updated.none { it.infoHash.equals(hash, true) }) {
                resumes.forgetTorrent(hash)
                if (validDownloadHash(hash)) File(appContext.filesDir, "series-meta/$hash.torrent").delete()
            }
            if (kept.isNotEmpty() && !entry.deletionPending) {

                val info = runCatching { TorrentInfo(File(entry.torrentPath).readBytes()) }.getOrNull()
                if (info == null || !info.infoHashV1().toString().equals(hash, true) ||
                    !addToSession(info, dir, kept)) failed.add(key)
            }
            diagnostic { Log.i(TAG, "Library entry deleted, remaining=${kept.size}") }
            return null
        } catch (e: Exception) {
            failed.add(key)
            diagnostic { Log.w(TAG, "Cannot remove download: ${e.javaClass.simpleName}") }
            return TransferFailure.FAILED
        } finally {
            finishRemoval()
        }
    }

    private fun finishRemoval() {
        releaseUnusedPools()

        if (owners.isEmpty() && inPlayer.isEmpty()) LibraryService.dismiss(appContext)
    }

    fun resumeSaved() {
        val snapshot = synchronized(lock) { entries.toList() }
        if (snapshot.isEmpty()) return
        for (entry in snapshot) {
            if (entry.deletionPending) continue
            val bytes = File(entry.torrentPath)
            if (!bytes.isFile || !File(entry.savePath).exists()) {
                failed.add(entry.key)
                continue
            }
            val info = try {
                TorrentInfo(bytes.readBytes())
            } catch (_: Exception) {
                failed.add(entry.key)
                continue
            }
            synchronized(lock) {
                if (entries.none { it === entry } || entry.key in inPlayer || entry.key in retiring ||
                    live[entry.key]?.isValid == true) return@synchronized
                if (info.infoHashV1().toString().equals(entry.infoHash, true) &&
                    addToSession(info, File(entry.savePath), entry.files)) {
                    LibraryService.keepRunning(appContext)
                } else failed.add(entry.key)
            }
        }
    }

    private fun addToSession(info: TorrentInfo, saveDir: File, files: List<LibraryFile>): Boolean {
        val rolling = files.any(::isPartial)
        val key = LibraryKey(info.infoHashV1().toString().lowercase(), saveDir.absolutePath)
        if (key in retiring) return false
        val running = ensureSession(rolling, key) ?: return false
        val partBytes = files.firstOrNull()?.partBytes ?: 0L
        val priorities = TorrentParts.priorities(info, files.map { it.index }, partBytes)
        failed.remove(key)
        val previous = owners.put(key, running)
        if (previous != null && previous !== running) {

            live.remove(key)?.takeIf { it.isValid }?.let { old ->
                old.pause()
                previous.remove(old)
            }
            releaseUnusedPools()
        }
        val existing = findHandle(running, key)
        if (existing != null && existing.isValid) {
            applyPiecePlan(existing, info, files)
            existing.resume()
            return true
        }
        return try {
            val checkpoint = resumes.get(key)
            if (checkpoint != null) diagnostic { Log.i(TAG, "Restoring verified download state") }
            TorrentSelection.add(
                running, TorrentParts.onDisk(info, partBytes), saveDir, priorities, TorrentFlags.AUTO_MANAGED, checkpoint,
            )
            schedulePiecePlan(key, info, files)
            true
        } catch (e: Exception) {
            diagnostic { Log.w(TAG, "library add ${e.javaClass.simpleName}") }
            false
        }
    }

    private fun findHandle(session: SessionManager, key: LibraryKey): TorrentHandle? {
        live[key]?.let { if (it.isValid) return it }
        val handle = session.find(com.frostwire.jlibtorrent.Sha1Hash(key.hash)) ?: return null
        if (!handle.isValid) return null
        live[key] = handle
        limitBackgroundWriter(key, handle)
        return handle
    }

    private fun ensureSession(rolling: Boolean, key: LibraryKey): SessionManager? {
        val occupied = owners.filterKeys { it.hash == key.hash && it != key }.values
        val port = pools.entries.firstOrNull { (port, pool) ->
            (port == BUFFER_PORT) == rolling && pool.session === owners[key]
        }?.key ?: when {
            rolling -> BUFFER_PORT
            pools[LIBRARY_PORT]?.session !in occupied -> LIBRARY_PORT
            else -> generateSequence(BUFFER_PORT + 1) { it + 1 }.first { pools[it]?.session !in occupied }
        }
        pools[port]?.session?.let { if (it.isRunning) return it }
        val created = SessionManager(false)
        val network = PhysicalNetworkBinder(appContext) { bind -> applyListen(created, bind, port) }
        return try {
            created.addListener(PlaybackDisk)
            created.addListener(resumes)
            created.start()
            if (rolling) RollingBufferNetwork.configure(created)
            network.start()
            applyListen(created, network.currentBind(), port)
            pools[port] = Pool(created, network)
            created
        } catch (e: Exception) {
            runCatching { network.stop() }
            runCatching { created.stop() }
            diagnostic { Log.w(TAG, "library session ${e.javaClass.simpleName}") }
            null
        }
    }

    private fun releaseUnusedPools() {
        val iterator = pools.values.iterator()
        while (iterator.hasNext()) {
            val pool = iterator.next()
            if (owners.containsValue(pool.session)) continue
            iterator.remove()
            runCatching { pool.network.stop() }
            runCatching { pool.session.stop() }
        }
    }

    private fun stopSession() {
        resumes.clear()
        live.clear()
        throttled.clear()
        owners.clear()
        releaseUnusedPools()
    }

    private fun applyListen(session: SessionManager, bind: PhysicalBind, port: Int) {
        val pack = SettingsPack()
        val iface = bind.outgoingInterfaces.takeIf { bind.bound && it.isNotBlank() }
        pack.listenInterfaces(if (iface == null) "0.0.0.0:$port" else "$iface:$port")
        if (iface != null) {
            pack.setString(settings_pack.string_types.outgoing_interfaces.swigValue(), iface)
        }
        pack.setEnableDht(true)
        pack.setEnableLsd(true)
        pack.activeSeeds(8)
        pack.activeDownloads(2)
        pack.connectionsLimit(56)
        pack.maxQueuedDiskBytes(8 * 1024 * 1024)
        try {
            session.applySettings(pack)
        } catch (e: Exception) {
            diagnostic { Log.w(TAG, "library bind ${e.javaClass.simpleName}") }
        }
    }

    private fun readCatalog(): List<LibraryEntry> {
        if (!catalogFile.exists()) return emptyList()
        return try {
            json.decodeFromString(LibraryCatalog.serializer(), android.util.AtomicFile(catalogFile).readFully().decodeToString()).entries
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeCatalog(snapshot: List<LibraryEntry> = entries) {
        catalogFile.parentFile?.mkdirs()
        val atomic = android.util.AtomicFile(catalogFile)
        val out = atomic.startWrite()
        try {
            out.write(json.encodeToString(LibraryCatalog(snapshot)).toByteArray())
            atomic.finishWrite(out)
        } catch (e: Exception) {
            atomic.failWrite(out)
            throw e
        }
    }

    private fun storedFiles(
        info: TorrentInfo,
        wanted: List<LibraryFile>,
        storeBytes: Long,
        resumeByte: Long,
        preferredFileIndex: Int,
    ): List<LibraryFile> {
        if (storeBytes <= 0L) return wanted.map { it.copy(storeBytes = 0L, resumeByte = 0L) }
        val listing = info.files()
        val all = (0 until listing.numFiles()).map { index ->
            SelectedTorrentFile(index, listing.filePath(index), listing.fileSize(index))
        }
        val wantedIds = wanted.map { it.index }.toSet()
        val pool = all.filter { it.index in wantedIds }
        val picked = pool.firstOrNull { it.index == preferredFileIndex }
            ?: TorrentFileSelector.selectLargestVideo(pool)
            ?: pool.maxByOrNull { it.size }
            ?: return emptyList()
        val chain = DvdTitleChain.expand(picked, all)
        val plan = PlaybackDownload.planFiles(
            chain.map { it.index to it.size },
            storeBytes,
            resumeByte,
        )
        return plan.mapNotNull { cap ->
            val file = chain.first { it.index == cap.index }
            val relative = safeRelative(file.path) ?: return@mapNotNull null
            LibraryFile(cap.index, relative, file.size, cap.storeBytes, cap.resumeByte)
        }
    }

    private fun schedulePiecePlan(key: LibraryKey, info: TorrentInfo, files: List<LibraryFile>) {
        if (!PlaybackDownload.piecePlanAfterAdd(files.size)) return
        val running = owners[key] ?: return
        val existing = findHandle(running, key)
        if (existing != null && existing.isValid) {
            applyPiecePlan(existing, info, files)
            return
        }
        thread(name = "tvtp-library-window", isDaemon = true) {
            var applied = false
            for (attempt in 1..40) {
                Thread.sleep(50)
                val handle = synchronized(lock) {
                    if (owners[key] !== running || key in retiring) return@thread
                    findHandle(running, key)?.takeIf { it.isValid }
                }
                if (handle == null) continue
                synchronized(lock) {
                    val current = entries.firstOrNull { it.key == key }
                    if (current != null && key !in inPlayer && handle.isValid) applyPiecePlan(handle, info, current.files)
                }
                applied = true
                break
            }
            if (!applied) synchronized(lock) {
                if (owners[key] === running && live[key]?.isValid != true) failed.add(key)
                diagnostic { Log.w(TAG, "Library window unavailable") }
            }
        }
    }

    private fun applyPiecePlan(handle: TorrentHandle, info: TorrentInfo, files: List<LibraryFile>) {
        val storage = info.files()
        val partBytes = files.firstOrNull()?.partBytes ?: 0L
        val filePriorities = TorrentParts.priorities(info, files.map { it.index }, partBytes)
        TorrentSelection.update(handle, filePriorities)
        val pieceLength = info.pieceLength()

        val pieces = Priority.array(Priority.IGNORE, info.numPieces())
        for (file in files) {
            if (file.index < 0 || file.index >= storage.numFiles()) continue
            val size = storage.fileSize(file.index)
            val offset = storage.fileOffset(file.index)
            if (pieceLength <= 0 || size <= 0L) continue
            val wanted = if (!isPartial(file)) {
                val first = (offset / pieceLength).toInt()
                val last = ((offset + size - 1) / pieceLength).toInt()
                (first..last).toList()
            } else {
                PlaybackDownload.prefixPieces(
                    fileOffset = offset,
                    fileSize = size,
                    pieceLength = pieceLength,
                    resumeByte = file.resumeByte,
                    storeBytes = file.storeBytes,
                ).toList()
            }
            for (piece in wanted) {
                if (piece in pieces.indices) pieces[piece] = Priority.NORMAL
            }
        }
        handle.clearPieceDeadlines()
        handle.prioritizePieces(pieces)
        handle.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)

        val opening = files.firstOrNull { isPlayable(it.relativePath) && it.sizeBytes > 0 }
        if (opening != null && pieceLength > 0) {
            val offset = storage.fileOffset(opening.index)
            val head = (offset / pieceLength).toInt()
            val tail = ((offset + opening.sizeBytes - 1) / pieceLength).toInt()
            for (piece in head..minOf(head + 7, tail)) {
                if (piece in pieces.indices && pieces[piece] != Priority.IGNORE) handle.setPieceDeadline(piece, (piece - head) * 120)
            }
            if (tail in pieces.indices && pieces[tail] != Priority.IGNORE && tail > head + 7) {
                handle.setPieceDeadline(tail, 120)
            }
        }
        diagnostic { Log.i(TAG, "library prefix files=${files.size}") }
    }

    private fun slideResume(files: List<LibraryFile>, fileIndex: Int, playByte: Long): List<LibraryFile> {
        if (playByte <= 0L) return files
        val partials = files.filter { isPartial(it) }
        return files.map { file ->
            val hit = when {
                !isPartial(file) -> false
                file.index == fileIndex -> true
                fileIndex < 0 && partials.size == 1 && partials[0].index == file.index -> true
                else -> false
            }
            if (hit) file.copy(resumeByte = playByte.coerceAtMost((file.sizeBytes - 1).coerceAtLeast(0L))) else file
        }
    }

    private fun isPartial(file: LibraryFile): Boolean =
        file.sizeBytes > 0L && file.storeBytes in 1 until file.sizeBytes

    private fun isPlayable(path: String): Boolean =
        TorrentFileSelector.isVideoPath(path) && !TorrentFileSelector.isSamplePath(path)

    private fun safeRelative(path: String): String? {
        val normalized = path.replace('\\', '/').trim().trimStart('/')
        if (normalized.isBlank() || normalized.split('/').any { it == ".." }) return null
        return normalized
    }

    companion object {
        private const val TAG = "LocalSeed"
        private const val LIBRARY_PORT = 6884
        private const val BUFFER_PORT = 6885
    }
}

data class SavedLocalFile(
    val index: Int,
    val file: File,
)

@Serializable
data class LibraryFile(
    val index: Int,
    val relativePath: String,
    val sizeBytes: Long,

    val storeBytes: Long = 0L,

    val resumeByte: Long = 0L,
    val partBytes: Long = 0L,
    val firstPart: Int = index,
) {
    fun verifiedBytes(progress: LongArray): Long {
        val count = TorrentParts.count(sizeBytes, partBytes)
        return (firstPart until firstPart + count).sumOf { progress.getOrNull(it) ?: 0L }
    }
}

data class LibraryPlayback(
    val saveDir: File,
    val partial: Boolean,
    val storeBytes: Long,
    val index: Int,
    val handle: TorrentHandle,
    val partBytes: Long = 0L,
    val original: TorrentInfo? = null,
)

@Serializable
data class LibraryEntry(
    val infoHash: String,
    val magnet: String,
    val title: String,
    val releaseUrl: String = "",
    val savePath: String,
    val torrentPath: String,
    val files: List<LibraryFile>,
    val deletionPending: Boolean = false,
)

@Serializable
data class LibraryCatalog(
    val entries: List<LibraryEntry> = emptyList(),
)
