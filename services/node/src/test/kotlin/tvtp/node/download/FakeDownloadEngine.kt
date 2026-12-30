package tvtp.node.download

import java.nio.file.Files
import java.nio.file.Path

class FakeDownloadEngine(
    saveDir: Path,
    files: Map<String, List<ListedFile>>,
) : DownloadEngine {
    private val memory = MemoryDownloadDisk(saveDir)
    private val library = DownloadLibrary(MapTorrentFiles(files), memory)

    override fun startOrResume(request: DownloadCommand): TorrentView = library.startOrResume(request)

    override fun list(): List<TorrentView> = library.list()

    override fun remove(infoHash: String, fileIndexes: Set<Int>?): RemoveResult =
        library.remove(infoHash, fileIndexes)

    override fun storage(): StorageView = library.storage()

    override fun close() = library.close()

    fun setLocalBytes(infoHash: String, index: Int, bytes: Long) {
        memory.setBytes(infoHash, downloadRelativePath(index), bytes)
    }

    fun localBytes(infoHash: String, index: Int): Long =
        memory.bytesPresent(infoHash, downloadRelativePath(index))
}

class MapTorrentFiles(
    private val files: Map<String, List<ListedFile>>,
) : TorrentFileListing {
    override fun list(infoHash: String): List<ListedFile> =
        files[infoHash.trim().lowercase()].orEmpty()
}

class MemoryDownloadDisk(saveDir: Path) : DownloadDisk {
    override val saveDirectory: Path = saveDir.toAbsolutePath().normalize()
    private val bytes = mutableMapOf<Pair<String, String>, Long>()
    private var session: List<TorrentRecord> = emptyList()

    init {
        Files.createDirectories(saveDirectory)
    }

    override fun freeBytes(): Long = saveDirectory.toFile().usableSpace

    override fun readSession(): List<TorrentRecord> = session

    override fun writeSession(torrents: List<TorrentRecord>) {
        session = torrents.toList()
    }

    override fun ensureTorrentDir(infoHash: String) = Unit

    override fun torrentDirectory(infoHash: String): Path =
        saveDirectory.resolve(checkedInfoHash(infoHash))

    override fun bytesPresent(infoHash: String, relativePath: String): Long =
        bytes[checkedInfoHash(infoHash) to relativePath] ?: 0L

    fun setBytes(infoHash: String, relativePath: String, value: Long) {
        bytes[checkedInfoHash(infoHash) to relativePath] = value
    }

    override fun deleteFile(infoHash: String, relativePath: String) {
        bytes.remove(checkedInfoHash(infoHash) to relativePath)
    }

    override fun deleteTorrent(infoHash: String) {
        val hash = checkedInfoHash(infoHash)
        bytes.keys.removeIf { it.first == hash }
    }
}
