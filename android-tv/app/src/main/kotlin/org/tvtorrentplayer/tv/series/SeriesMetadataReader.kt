package org.tvtorrentplayer.tv.series

import org.tvtorrentplayer.tv.diagnostic
import android.content.Context
import android.util.Log
import com.frostwire.jlibtorrent.SessionManager
import com.frostwire.jlibtorrent.SettingsPack
import com.frostwire.jlibtorrent.TorrentInfo
import com.frostwire.jlibtorrent.swig.settings_pack
import org.tvtorrentplayer.tv.vpn.PhysicalBind
import org.tvtorrentplayer.tv.vpn.PhysicalNetworkBinder
import java.io.File

class SeriesMetadataReader(
    context: Context,
    private val cacheDir: File = File(context.filesDir, "series-meta"),
) {
    private val appContext = context.applicationContext

    fun read(magnet: String): TorrentMetadata? {
        if (magnet.isBlank()) return null
        val known = InfoHashHex.fromMagnet(magnet)
        if (known != null) {
            cached(known)?.let { return it }
        }
        val bytes = fetch(magnet) ?: return null
        val meta = decode(bytes) ?: return null
        if (known != null && meta.infoHash != known) return null
        return remember(meta)
    }

    internal fun fromFile(bytes: ByteArray): Pair<TorrentMetadata, String>? {
        val info = parse(bytes) ?: return null
        val meta = decode(bytes, info) ?: return null
        val magnet = info.makeMagnetUri()
        if (InfoHashHex.fromMagnet(magnet) != meta.infoHash) return null
        return remember(meta) to magnet
    }

    private fun remember(meta: TorrentMetadata): TorrentMetadata {
        cacheDir.mkdirs()
        File(cacheDir, "${meta.infoHash}.torrent").writeBytes(meta.torrentBytes)
        return meta
    }

    fun cached(infoHash: String): TorrentMetadata? {
        if (!infoHash.matches(Regex("[0-9a-fA-F]{40}"))) return null
        val file = File(cacheDir, "$infoHash.torrent")
        if (!file.isFile || file.length() <= 0L) return null
        return decode(file.readBytes())?.takeIf { it.infoHash.equals(infoHash, ignoreCase = true) }
    }

    fun saved(hash: String, source: File): TorrentMetadata? =
        if (!source.isFile) null else decode(source.readBytes())?.takeIf { it.infoHash.equals(hash, true) }

    private fun parse(bytes: ByteArray): TorrentInfo? = try {
        TorrentInfo(bytes).takeIf { it.isValid }
    } catch (_: Exception) {
        null
    }

    private fun decode(bytes: ByteArray): TorrentMetadata? = parse(bytes)?.let { decode(bytes, it) }

    private fun decode(bytes: ByteArray, info: TorrentInfo): TorrentMetadata? {
        val hash = info.infoHashV1().toString().lowercase()
        if (hash.isBlank() || hash.all { it == '0' }) return null
        val storage = info.files()
        val files = ArrayList<TorrentFileMeta>(storage.numFiles())
        for (index in 0 until storage.numFiles()) {
            files.add(TorrentFileMeta(index, storage.filePath(index), storage.fileSize(index)))
        }
        return TorrentMetadata(hash, files, bytes)
    }

    private fun fetch(magnet: String): ByteArray? {
        val session = SessionManager(false)
        val binder = PhysicalNetworkBinder(appContext) { bind -> applyListen(session, bind) }
        val temp = File(cacheDir, "fetch-${System.nanoTime()}")
        temp.mkdirs()
        return try {
            session.start()
            binder.start()
            applyListen(session, binder.currentBind())
            val bytes = session.fetchMagnet(magnet, TIMEOUT_SECONDS, temp)
            if (bytes == null || bytes.isEmpty()) null else bytes
        } catch (e: Exception) {
            diagnostic { Log.w(TAG, "metadata ${e.javaClass.simpleName}") }
            null
        } finally {
            binder.stop()
            try {
                session.stop()
            } catch (_: Exception) {
            }
            temp.deleteRecursively()
        }
    }

    private fun applyListen(session: SessionManager, bind: PhysicalBind) {
        val pack = SettingsPack()
        val iface = bind.outgoingInterfaces.takeIf { bind.bound && it.isNotBlank() }
        pack.listenInterfaces(if (iface == null) "0.0.0.0:$METADATA_PORT" else "$iface:$METADATA_PORT")
        if (iface != null) {
            pack.setString(settings_pack.string_types.outgoing_interfaces.swigValue(), iface)
        }
        pack.setEnableDht(true)
        pack.setEnableLsd(true)
        try {
            session.applySettings(pack)
        } catch (e: Exception) {
            diagnostic { Log.w(TAG, "metadata bind ${e.javaClass.simpleName}") }
        }
    }

    companion object {
        private const val TAG = "SeriesMetadata"
        private const val METADATA_PORT = 6883
        private const val TIMEOUT_SECONDS = 40
    }
}
