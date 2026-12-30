package tvtp.node.download

import java.nio.file.Path
import kotlin.io.path.Path

class SeedingDownloadEngine(
    saveDir: Path,
    private val wire: TorrentWire = JlibtorrentWire(),
) : DownloadEngine {
    private val disk = DiskDownloadEngine(saveDir, wire)

    @Synchronized
    override fun startOrResume(request: DownloadCommand): TorrentView {
        val view = disk.startOrResume(request)
        val saveDirectory = Path(view.savePath)
        wire.add(request, saveDirectory)
        wire.prioritize(
            infoHash = request.infoHash,
            wantAll = request.scope == DownloadScope.ALL,
            fileIndexes = request.fileIndexes,
        )
        wire.seed(request.infoHash)
        return (disk.list().firstOrNull { it.infoHash == view.infoHash } ?: view).withProgress()
    }

    override fun list(): List<TorrentView> = disk.list().map { it.withProgress() }

    private fun TorrentView.withProgress(): TorrentView {
        val verified = wire.verifiedBytes(infoHash) ?: return this
        val measured = files.map { file ->
            file.copy(bytesPresent = verified.getOrNull(file.index)?.coerceAtLeast(0) ?: 0L)
        }
        return copy(files = measured, progress = progressOf(measured), seeding = seedingOf(measured))
    }

    @Synchronized
    override fun remove(infoHash: String, fileIndexes: Set<Int>?): RemoveResult {
        wire.remove(infoHash, fileIndexes)
        return disk.remove(infoHash, fileIndexes)
    }

    override fun storage(): StorageView = disk.storage()

    override fun close() {
        try {
            wire.close()
        } finally {
            disk.close()
        }
    }
}
