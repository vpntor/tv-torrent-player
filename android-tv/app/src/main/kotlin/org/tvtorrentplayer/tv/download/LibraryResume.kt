package org.tvtorrentplayer.tv.download

import org.tvtorrentplayer.tv.diagnostic
import android.util.AtomicFile
import android.util.Log
import com.frostwire.jlibtorrent.AddTorrentParams
import com.frostwire.jlibtorrent.AlertListener
import com.frostwire.jlibtorrent.TorrentHandle
import com.frostwire.jlibtorrent.TorrentStatus
import com.frostwire.jlibtorrent.alerts.Alert
import com.frostwire.jlibtorrent.alerts.AlertType
import com.frostwire.jlibtorrent.alerts.CacheFlushedAlert
import com.frostwire.jlibtorrent.alerts.SaveResumeDataAlert
import com.frostwire.jlibtorrent.alerts.TorrentAlert
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest

internal fun TorrentStatus.checking() = state() == TorrentStatus.State.CHECKING_FILES ||
    state() == TorrentStatus.State.CHECKING_RESUME_DATA

internal class LibraryResume(
    private val directory: File,
    private val scope: CoroutineScope,
    private val lookup: (LibraryKey) -> LibraryEntry?,
) : AlertListener {
    private val writes = LibraryWrites<TorrentHandle>()

    fun detach(key: LibraryKey) = writes.remove(key)
    fun clear() = writes.clear()

    fun waiting(entry: LibraryEntry, h: TorrentHandle, progress: LongArray): Set<Int> {
        val completed = entry.files.filter {
            it.storeBytes == 0L && it.sizeBytes > 0 && it.verifiedBytes(progress) >= it.sizeBytes
        }.mapTo(mutableSetOf()) { it.index }
        return writes.waiting(entry.key, h, completed, android.os.SystemClock.elapsedRealtime()) {
            h.flushCache()
        }
    }

    override fun types() = intArrayOf(
        AlertType.CACHE_FLUSHED.swig(),
        AlertType.TORRENT_FINISHED.swig(), AlertType.TORRENT_CHECKED.swig(), AlertType.SAVE_RESUME_DATA.swig(),
    )

    override fun alert(alert: Alert<*>) {
        if (alert !is TorrentAlert<*>) return
        try {
            val h = alert.handle()
            if (!h.isValid) return
            val hash = h.infoHash().toString().lowercase()
            val entry = lookup(LibraryKey(hash, h.savePath())) ?: return
            if (alert is CacheFlushedAlert && !writes.flushed(entry.key, h)) return
            if (entry.files.any { it.storeBytes != 0L }) return
            if (alert is SaveResumeDataAlert) {

                val params = alert.params()
                params.downloadLimit(0)
                params.peers(emptyList())
                val data = AddTorrentParams.writeResumeData(params).bencode()
                scope.launch(Dispatchers.IO) {
                    runCatching { persist(entry, data) }.onFailure {
                        diagnostic { Log.w(TAG, "Cannot store resume state: ${it.javaClass.simpleName}") }
                    }
                }
            } else {
                val state = h.status(true)
                if (state.isFinished && !state.checking() && state.errorCode().value() == 0) {
                    val progress = h.fileProgress(TorrentHandle.PIECE_GRANULARITY)
                    if (entry.files.all { it.verifiedBytes(progress) >= it.sizeBytes } &&
                        waiting(entry, h, progress).isEmpty()) {

                        h.saveResumeData()
                    }
                }
            }
        } catch (e: Exception) {
            diagnostic { Log.w(TAG, "Resume state unavailable: ${e.javaClass.simpleName}") }
        }
    }

    @Synchronized
    private fun persist(entry: LibraryEntry, data: ByteArray) {
        if (data.isEmpty() || lookup(entry.key) !== entry) return
        val target = path(entry) ?: return
        if (target.exists()) return
        directory.mkdirs()
        val out = AtomicFile(target)
        val stream = out.startWrite()
        try {
            stream.write(data)
            out.finishWrite(stream)
        } catch (e: Exception) {
            out.failWrite(stream)
            throw e
        }
        diagnostic { Log.i(TAG, "Stored verified download state") }
    }

    fun get(key: LibraryKey): File? {
        if (!directory.exists()) return null
        val entry = lookup(key) ?: return null
        return path(entry)?.takeIf { it.isFile && it.length() > 0L }
    }

    private fun path(entry: LibraryEntry): File? {
        val key = fingerprint(entry) ?: return null
        return File(directory, "${entry.infoHash}-$key.fastresume")
    }

    @Synchronized
    fun forget(entry: LibraryEntry) {

        path(entry)?.delete()
    }

    @Synchronized
    fun forgetTorrent(hash: String) {
        if (!validDownloadHash(hash)) return
        directory.listFiles().orEmpty().filter {
            it.name.startsWith("$hash-", ignoreCase = true) && it.name.endsWith(".fastresume")
        }.forEach { it.delete() }
    }

    companion object {
        private const val TAG = "LocalSeed"

        internal fun fingerprint(entry: LibraryEntry): String? {
            if (entry.files.isEmpty() || entry.files.any { it.storeBytes != 0L }) return null
            val digest = MessageDigest.getInstance("SHA-256")
            fun record(value: String) {
                digest.update(value.toByteArray())
                digest.update(0.toByte())
            }
            record(entry.infoHash)
            record(entry.savePath)
            for (file in entry.files) {
                record("${file.index} ${file.partBytes} ${file.sizeBytes} ${file.relativePath}")
                var remaining = file.sizeBytes
                for (part in TorrentParts.paths(File(entry.savePath), file)) {
                    val size = if (file.partBytes > 0) minOf(file.partBytes, remaining) else remaining
                    val modified = part.lastModified()
                    if (!part.isFile || part.length() != size || modified <= 0L) return null
                    record("$size $modified")
                    remaining -= size
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
