package org.tvtorrentplayer.tv.parse

import org.tvtorrentplayer.tv.diagnostic
import android.content.Context
import android.util.Log
import com.frostwire.jlibtorrent.SessionManager
import com.frostwire.jlibtorrent.SessionParams
import com.frostwire.jlibtorrent.SettingsPack
import com.frostwire.jlibtorrent.TorrentBuilder
import com.frostwire.jlibtorrent.TorrentFlags
import com.frostwire.jlibtorrent.TorrentInfo
import com.frostwire.jlibtorrent.swig.settings_pack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.data.SettingsRepository
import org.tvtorrentplayer.tv.vpn.PhysicalBind
import org.tvtorrentplayer.tv.vpn.PhysicalNetworkBinder
import java.io.File

class KnowledgeSwarm(
    context: Context,
    private val settingsRepository: SettingsRepository,
    private val scope: CoroutineScope,
) {
    private val appContext = context.applicationContext
    private val root = File(appContext.filesDir, "parse-knowledge")
    private val store = ParseKnowledgeStore(appContext)
    private val session = SessionManager(false)
    @Volatile private var started = false
    @Volatile private var paused = false
    private var publishedSnapshot: String? = null
    private var publishedInfoHash: String? = null
    private var publishGeneration = 0
    private val bindLock = Any()

    fun start() {
        root.mkdirs()
        scope.launch(Dispatchers.IO) {
            delay(20_000)
            while (isActive) {
                val share = settingsRepository.settings.first().shareParseKnowledge
                if (!share) {
                    stopSession()
                    delay(15_000)
                    continue
                }
                runCatching { cycle() }.onFailure {
                    diagnostic { Log.w(TAG, "knowledge cycle: ${it.javaClass.simpleName}") }
                }
                delay(CYCLE_MS)
            }
        }
    }

    private suspend fun cycle() {
        ensureSession()
        if (synchronized(bindLock) { !started || paused }) return
        val snapshotFile = File(root, SNAPSHOT_NAME)
        val packed = KnowledgeExchange.packSnapshot(store.all())
        val infoHash = resolveInfoHash(snapshotFile, packed) ?: return
        waitForDht()
        val remote = readPointer()
        val merged = KnowledgeExchange.mergePointerHashes(infoHash, remote)
        writePointer(merged)
        for (hash in merged) {
            if (hash.equals(infoHash, ignoreCase = true)) continue
            ingest(hash)
        }
    }

    private fun resolveInfoHash(snapshotFile: File, packed: String): String? {
        val generation = synchronized(bindLock) {
            val decision = KnowledgeExchange.snapshotPublishDecision(
                publishedSnapshot,
                packed,
                publishedInfoHash,
            )
            if (!decision.republish) return decision.infoHash
            publishGeneration
        }
        writeSnapshotIfChanged(snapshotFile, packed)
        val hex = publish(snapshotFile) ?: return null
        synchronized(bindLock) {
            if (generation == publishGeneration) {
                publishedSnapshot = packed
                publishedInfoHash = hex
            }
        }
        return hex
    }

    private fun writeSnapshotIfChanged(snapshotFile: File, packed: String) {
        val next = packed.toByteArray(Charsets.UTF_8)
        val existing = if (snapshotFile.isFile) runCatching { snapshotFile.readBytes() }.getOrNull() else null
        if (existing != null && existing.contentEquals(next)) return
        snapshotFile.writeText(packed)
    }

    private fun publish(snapshotFile: File): String? {
        val built = TorrentBuilder()
            .path(snapshotFile)
            .pieceSize(16 * 1024)
            .flags(TorrentBuilder.V1_ONLY)
            .creator("tv-torrent-player")
            .addTracker(KnowledgeExchange.TRACKER, 0)
            .generate()
        val torrentBytes = built.entry().bencode()
        val info = TorrentInfo(torrentBytes)
        session.download(info, root)
        session.find(info)?.setFlags(TorrentFlags.SEED_MODE)
        val hex = info.infoHashV1().toString().lowercase()
        diagnostic { Log.i(TAG, "Seeding metadata") }
        return hex.takeIf { it.length == 40 }
    }

    private suspend fun waitForDht() {
        repeat(8) {
            if (session.dhtNodes() > 0) return
            delay(2_000)
        }
    }

    private fun readPointer(): List<String> {
        val item = session.dhtGetItem(
            KnowledgeExchange.hexToBytes(KnowledgeExchange.DISCOVERY_PUBLIC_HEX),
            KnowledgeExchange.DHT_SALT.toByteArray(),
            8,
        ) ?: return emptyList()
        val text = runCatching { item.item.string() }.getOrNull().orEmpty()
        return KnowledgeExchange.unpackInfoHashes(text)
    }

    private fun writePointer(hashes: List<String>) {
        val packed = KnowledgeExchange.packInfoHashes(hashes)
        if (packed.isEmpty()) return
        session.dhtPutItem(
            KnowledgeExchange.hexToBytes(KnowledgeExchange.DISCOVERY_PUBLIC_HEX),
            KnowledgeExchange.hexToBytes(KnowledgeExchange.DISCOVERY_SECRET_HEX),
            com.frostwire.jlibtorrent.Entry(packed),
            KnowledgeExchange.DHT_SALT.toByteArray(),
        )
    }

    private suspend fun ingest(infoHash: String) {
        val dir = File(root, infoHash)
        dir.mkdirs()
        val magnet = KnowledgeExchange.magnet(infoHash)
        session.download(magnet, dir, TorrentFlags.AUTO_MANAGED)
        val file = File(dir, SNAPSHOT_NAME)
        repeat(6) {
            if (file.isFile && file.length() > 2) return@repeat
            delay(5_000)
        }
        if (!file.isFile) return
        val incoming = runCatching { KnowledgeExchange.unpackSnapshot(file.readText()) }.getOrDefault(emptyList())
        for (submission in incoming) {
            store.upsert(submission)
        }
    }

    private fun ensureSession() = applySession(sharing = true)

    private fun applySession(sharing: Boolean) {
        synchronized(bindLock) {
            when (KnowledgeExchange.knowledgeSessionAction(started, sessionPaused(), sharing)) {
                KnowledgeExchange.KnowledgeSessionAction.START -> startSessionLocked()
                KnowledgeExchange.KnowledgeSessionAction.RESUME -> resumeSessionLocked()
                KnowledgeExchange.KnowledgeSessionAction.PAUSE -> pauseSessionLocked()
                KnowledgeExchange.KnowledgeSessionAction.IDLE -> Unit
            }
        }
    }

    private fun sessionPaused(): Boolean {
        if (!started) return false
        return paused || runCatching { session.isPaused }.getOrDefault(paused)
    }

    private fun startSessionLocked() {
        val pack = SettingsPack()
        pack.listenInterfaces("0.0.0.0:$LISTEN_PORT")
        pack.setEnableDht(true)
        pack.setEnableLsd(true)
        session.start(SessionParams(pack))
        session.uploadRateLimit(200 * 1024)
        session.downloadRateLimit(200 * 1024)
        session.maxActiveDownloads(2)
        session.maxActiveSeeds(2)
        started = true
        paused = false
        PhysicalNetworkBinder(appContext, ::applyPhysical).start()
    }

    private fun resumeSessionLocked() {
        if (runCatching { session.resume() }.isSuccess) paused = false
    }

    private fun pauseSessionLocked() {
        if (runCatching { session.pause() }.isSuccess) paused = true
    }

    private fun applyPhysical(bind: PhysicalBind) {
        synchronized(bindLock) {
            if (!started || !bind.bound) return
            val pack = SettingsPack()
            pack.setString(
                settings_pack.string_types.outgoing_interfaces.swigValue(),
                bind.outgoingInterfaces,
            )
            pack.setString(
                settings_pack.string_types.listen_interfaces.swigValue(),
                "0.0.0.0:$LISTEN_PORT",
            )
            session.applySettings(pack)
        }
    }

    private fun stopSession() = applySession(sharing = false)

    fun resetFiles() {
        synchronized(bindLock) {
            publishGeneration += 1
            publishedSnapshot = null
            publishedInfoHash = null
        }
        root.listFiles()?.forEach { it.deleteRecursively() }
        root.mkdirs()
    }

    companion object {
        private const val TAG = "KnowledgeSwarm"
        private const val LISTEN_PORT = 6882
        private const val SNAPSHOT_NAME = "knowledge.json"
        private const val CYCLE_MS = 10 * 60 * 1000L
    }
}
