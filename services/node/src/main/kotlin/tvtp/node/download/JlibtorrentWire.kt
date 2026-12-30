package tvtp.node.download

import com.frostwire.jlibtorrent.AlertListener
import com.frostwire.jlibtorrent.Priority
import com.frostwire.jlibtorrent.SessionManager
import com.frostwire.jlibtorrent.SessionParams
import com.frostwire.jlibtorrent.SettingsPack
import com.frostwire.jlibtorrent.Sha1Hash
import com.frostwire.jlibtorrent.TorrentFlags
import com.frostwire.jlibtorrent.TorrentHandle
import com.frostwire.jlibtorrent.TorrentInfo
import com.frostwire.jlibtorrent.alerts.Alert
import com.frostwire.jlibtorrent.alerts.AlertType
import com.frostwire.jlibtorrent.alerts.TorrentDeleteFailedAlert
import com.frostwire.jlibtorrent.alerts.TorrentDeletedAlert
import com.frostwire.jlibtorrent.swig.session_handle
import org.slf4j.LoggerFactory
import tvtp.node.util.ApiException
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class JlibtorrentWire(
    private val listenInterfaces: String = "0.0.0.0:6881",
    private val enableDht: Boolean = true,
) : TorrentWire {
    private val log = LoggerFactory.getLogger("tvtp.node.download")
    private val lock = Any()
    private val live = linkedMapOf<String, LiveTorrent>()
    private var session: SessionManager? = null
    private var worker: Thread? = null
    @Volatile private var running = false

    override fun add(request: DownloadCommand, saveDirectory: Path) {
        ensureSession()
        synchronized(lock) {
            live[request.infoHash] = live[request.infoHash]?.also { existing ->
                existing.saveDirectory = saveDirectory
            } ?: LiveTorrent(saveDirectory)
        }
        val sm = session ?: return
        if (find(request.infoHash) != null) return
        try {
            sm.download(request.magnet, saveDirectory.toFile(), TorrentFlags.AUTO_MANAGED)
        } catch (ex: Exception) {
            log.warn("torrent add failed: ${ex.javaClass.simpleName}")
            throw ApiException(500, "INTERNAL", "Torrent engine failed to add the download", true)
        }
    }

    fun addTorrent(info: TorrentInfo, saveDirectory: Path) {
        ensureSession()
        val hash = info.infoHashV1().toHex().lowercase()
        synchronized(lock) {
            live[hash] = live[hash] ?: LiveTorrent(saveDirectory)
        }
        val sm = session ?: return
        if (find(hash) != null) return
        try {
            sm.download(info, saveDirectory.toFile())
        } catch (ex: Exception) {
            log.warn("torrent add failed: ${ex.javaClass.simpleName}")
            throw ApiException(500, "INTERNAL", "Torrent engine failed to add the download", true)
        }
    }

    override fun prioritize(infoHash: String, wantAll: Boolean, fileIndexes: Set<Int>) {
        synchronized(lock) {
            val row = live[infoHash] ?: return
            row.wantAll = wantAll
            row.wanted.clear()
            row.wanted.addAll(fileIndexes)
            if (wantAll) {
                row.blocked.clear()
            } else {
                row.blocked.removeAll(fileIndexes)
            }
        }
        apply(infoHash)
    }

    override fun seed(infoHash: String) {
        val handle = find(infoHash) ?: return
        resumeForSeeding(handle)
    }

    override fun remove(infoHash: String, fileIndexes: Set<Int>?) {
        val hash = checkedInfoHash(infoHash)
        if (fileIndexes == null) {
            val handle = find(hash)
            synchronized(lock) { live.remove(hash) }
            val sm = session
            if (handle != null && sm != null) retire(sm, handle, hash)
            return
        }
        synchronized(lock) {
            val row = live[hash] ?: return
            row.wantAll = false
            row.blocked.addAll(fileIndexes)
            row.wanted.removeAll(fileIndexes.toSet())
        }
        apply(hash)
        find(hash)?.forceRecheck()
    }

    private fun retire(sm: SessionManager, handle: TorrentHandle, hash: String) {
        val done = CountDownLatch(1)
        val listener = object : AlertListener {
            override fun types() = intArrayOf(
                AlertType.TORRENT_DELETED.swig(), AlertType.TORRENT_DELETE_FAILED.swig(),
            )
            override fun alert(alert: Alert<*>) {
                val removed = when (alert) {
                    is TorrentDeletedAlert -> alert.infoHashes.v1
                    is TorrentDeleteFailedAlert -> alert.infoHash
                    else -> return
                }
                if (removed?.toHex().equals(hash, ignoreCase = true)) done.countDown()
            }
        }
        sm.addListener(listener)
        try {
            handle.unsetFlags(TorrentFlags.AUTO_MANAGED)
            handle.pause()
            sm.remove(handle, session_handle.delete_files)
            if (!done.await(5, TimeUnit.SECONDS)) {
                throw ApiException(503, "INTERNAL", "Torrent removal is still pending", true)
            }
        } finally {
            sm.removeListener(listener)
        }
    }

    override fun list(infoHash: String): List<ListedFile> {
        val handle = find(infoHash) ?: return emptyList()
        val info = handle.torrentFile() ?: return emptyList()
        val files = info.files()
        return (0 until files.numFiles()).map { index ->
            ListedFile(
                index = index,
                sizeBytes = files.fileSize(index),
                name = files.filePath(index),
            )
        }
    }

    override fun verifiedBytes(infoHash: String): LongArray? =
        find(infoHash)?.fileProgress(TorrentHandle.PIECE_GRANULARITY)

    fun filePrioritySwig(infoHash: String, index: Int): Int? {
        val handle = find(infoHash) ?: return null
        val info = handle.torrentFile() ?: return null
        if (index !in 0 until info.files().numFiles()) return null
        return handle.filePriority(index).swig()
    }

    fun isSeeding(infoHash: String): Boolean {
        val handle = find(infoHash) ?: return false
        val status = handle.status()
        return status.isSeeding
    }

    fun isSessionRunning(): Boolean = session?.isRunning == true

    override fun close() {
        running = false
        val thread = worker
        worker = null
        thread?.interrupt()
        thread?.join(2_000)
        val sm = session
        session = null
        sm?.stop()
        synchronized(lock) { live.clear() }
    }

    private fun ensureSession() {
        synchronized(lock) {
            if (session != null) return
            val sm = SessionManager(false)
            val pack = SettingsPack()
            pack.listenInterfaces(listenInterfaces)
            pack.setEnableDht(enableDht)
            pack.setEnableLsd(enableDht)
            pack.activeSeeds(32)
            pack.activeDownloads(8)
            try {
                sm.start(SessionParams(pack))
            } catch (ex: Exception) {
                log.warn("torrent session failed to start: ${ex.javaClass.simpleName}")
                sm.stop()
                throw ApiException(500, "INTERNAL", "Torrent engine failed to start", true)
            }
            sm.maxActiveSeeds(32)
            sm.maxActiveDownloads(8)
            session = sm
            running = true
            val thread = Thread(this::applyLoop, "tvtp-node-torrent")
            thread.isDaemon = true
            thread.start()
            worker = thread
            log.info("torrent session started")
        }
    }

    private fun applyLoop() {
        while (running) {
            val hashes = synchronized(lock) { live.keys.toList() }
            for (hash in hashes) {
                if (!running) return
                try {
                    apply(hash)
                    find(hash)?.let { resumeForSeeding(it) }
                } catch (ex: Exception) {
                    log.warn("torrent priority pass failed: ${ex.javaClass.simpleName}")
                }
            }
            try {
                Thread.sleep(400)
            } catch (_: InterruptedException) {
                return
            }
        }
    }

    private fun apply(infoHash: String) {
        val plan = synchronized(lock) { live[infoHash]?.plan() } ?: return
        // Wait for the first selection before setting file priorities.
        if (!plan.wantAll && plan.wanted.isEmpty() && plan.blocked.isEmpty()) return
        val handle = find(infoHash) ?: return
        val info = handle.torrentFile() ?: return
        val count = info.files().numFiles()
        if (count <= 0) return
        val priorities = Priority.array(Priority.IGNORE, count)
        val wanted = Priority.fromSwig(FILE_PRIORITY_NORMAL)
        for (index in 0 until count) {
            val selected = index !in plan.blocked && (plan.wantAll || index in plan.wanted)
            if (selected) priorities[index] = wanted
        }
        handle.prioritizeFiles(priorities)
    }

    private fun resumeForSeeding(handle: TorrentHandle) {
        if (!handle.isValid) return
        handle.resume()
        handle.unsetFlags(TorrentFlags.PAUSED)
    }

    private fun find(infoHash: String): TorrentHandle? {
        val sm = session ?: return null
        val hash = checkedInfoHash(infoHash)
        val found = sm.find(sha1(hash))
        if (found != null && found.isValid) return found
        val handles = sm.torrentHandles ?: return null
        for (handle in handles) {
            if (!handle.isValid) continue
            val hex = handle.torrentFile()?.infoHashV1()?.toHex()?.lowercase()
            if (hex == hash) return handle
        }
        return null
    }

    private fun sha1(hex: String): Sha1Hash {
        val bytes = ByteArray(20)
        for (index in 0 until 20) {
            val start = index * 2
            bytes[index] = hex.substring(start, start + 2).toInt(16).toByte()
        }
        return Sha1Hash(bytes)
    }

    private class LiveTorrent(var saveDirectory: Path) {
        var wantAll: Boolean = false
        val wanted: MutableSet<Int> = linkedSetOf()
        val blocked: MutableSet<Int> = linkedSetOf()

        fun plan(): PriorityPlan = PriorityPlan(wantAll, wanted.toSet(), blocked.toSet())
    }

    private data class PriorityPlan(
        val wantAll: Boolean,
        val wanted: Set<Int>,
        val blocked: Set<Int>,
    )
}
