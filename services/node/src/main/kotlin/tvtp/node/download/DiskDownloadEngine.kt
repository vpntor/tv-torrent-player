package tvtp.node.download

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import org.slf4j.LoggerFactory
import tvtp.node.http.ApiJson
import tvtp.node.util.ApiException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.comparisons.compareByDescending
import kotlin.io.path.exists
import kotlin.io.path.isRegularFile

class DiskDownloadEngine(
    saveDir: Path,
    listing: TorrentFileListing = EmptyTorrentFiles,
) : DownloadEngine by DownloadLibrary(listing, NodeDownloadDisk(saveDir))

@Serializable
private data class StoredSession(val torrents: List<TorrentRecord> = emptyList())

private class NodeDownloadDisk(saveDir: Path) : DownloadDisk {
    override val saveDirectory: Path = saveDir.toAbsolutePath().normalize()
    private val sessionFile = saveDirectory.resolve("session.json")
    private val log = LoggerFactory.getLogger("tvtp.node.download")

    init {
        Files.createDirectories(saveDirectory)
    }

    override fun freeBytes(): Long = saveDirectory.toFile().usableSpace

    override fun readSession(): List<TorrentRecord> {
        if (!sessionFile.isRegularFile()) return emptyList()
        val text = Files.readString(sessionFile)
        try {
            return ApiJson.decodeFromString<StoredSession>(text).torrents
        } catch (_: Exception) {
            log.warn("download session file is unreadable")
            throw IllegalStateException("download session file is unreadable")
        }
    }

    override fun writeSession(torrents: List<TorrentRecord>) {
        val payload = ApiJson.encodeToString(StoredSession(torrents))
        val tmp = saveDirectory.resolve("session.json.tmp")
        Files.writeString(tmp, payload)
        Files.move(tmp, sessionFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    override fun ensureTorrentDir(infoHash: String) {
        Files.createDirectories(torrentDirectory(infoHash))
    }

    override fun torrentDirectory(infoHash: String): Path =
        saveDirectory.resolve(checkedInfoHash(infoHash))

    override fun bytesPresent(infoHash: String, relativePath: String): Long {
        val path = resolveInside(torrentDirectory(infoHash), relativePath)
        if (!path.isRegularFile()) return 0L
        return Files.size(path)
    }

    override fun deleteFile(infoHash: String, relativePath: String) {
        val path = resolveInside(torrentDirectory(infoHash), relativePath)
        Files.deleteIfExists(path)
    }

    override fun deleteTorrent(infoHash: String) {
        deleteTree(torrentDirectory(infoHash))
    }
}

internal fun resolveInside(root: Path, relative: String): Path {
    if (relative.startsWith("/") || relative.contains("..")) {
        throw ApiException(400, "BAD_REQUEST", "file path is outside the save directory", false)
    }
    val base = root.toAbsolutePath().normalize()
    val child = base.resolve(relative).normalize()
    if (!child.startsWith(base)) {
        throw ApiException(400, "BAD_REQUEST", "file path is outside the save directory", false)
    }
    return child
}

internal fun deleteTree(root: Path) {
    if (!root.exists()) return
    Files.walk(root).use { walk ->
        walk.sorted(
            compareByDescending<Path> { it.nameCount }.thenByDescending { it.toString() },
        ).forEach { path ->
            Files.deleteIfExists(path)
        }
    }
}
