package org.tvtorrentplayer.tv.playback

import com.frostwire.jlibtorrent.AlertListener
import com.frostwire.jlibtorrent.TorrentHandle
import com.frostwire.jlibtorrent.TorrentStatus
import com.frostwire.jlibtorrent.alerts.Alert
import com.frostwire.jlibtorrent.alerts.AlertType
import com.frostwire.jlibtorrent.alerts.CacheFlushedAlert
import org.tvtorrentplayer.tv.download.checking
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

internal class PlaybackDisk(private val handle: TorrentHandle) {
    private var written: TorrentStatus? = null

    @Synchronized
    fun readable(piece: Int): Boolean {
        if (written?.containsPiece(piece) == true) return true
        val snapshot = handle.status(TorrentHandle.QUERY_PIECES)
        if (snapshot.checking() || !snapshot.containsPiece(piece)) return false
        if (!flush()) throw IOException("Timed out writing the playback buffer")
        written = snapshot
        return true
    }

    @Synchronized
    fun beforeEviction(): Boolean {
        written = null
        return flush()
    }

    @Synchronized fun invalidate() { written = null }

    private fun TorrentStatus.containsPiece(piece: Int) = pieces().let { piece in 0 until it.size() && it.getBit(piece) }

    private fun flush(): Boolean {
        val id = handle.id()
        val done = CountDownLatch(1)
        pending[id] = done
        try {
            handle.flushCache()
            repeat(120) {
                if (done.await(250, TimeUnit.MILLISECONDS)) return handle.isValid
                if (!handle.isValid) return false
            }
            return false
        } finally {
            pending.remove(id, done)
        }
    }

    companion object : AlertListener {
        private val pending = ConcurrentHashMap<Long, CountDownLatch>()

        override fun types() = intArrayOf(AlertType.CACHE_FLUSHED.swig())

        override fun alert(alert: Alert<*>) {
            if (alert is CacheFlushedAlert) pending[alert.handle().id()]?.countDown()
        }
    }
}
