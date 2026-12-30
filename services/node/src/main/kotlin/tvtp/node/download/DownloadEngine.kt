package tvtp.node.download

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import tvtp.node.util.ApiException
import java.nio.file.Path

const val FILE_PRIORITY_SKIP = 0
const val FILE_PRIORITY_NORMAL = 4

const val SEEDING_DOWNLOADING = "downloading"
const val SEEDING_SEEDING = "seeding"
const val SEEDING_STOPPED = "stopped"

private val INFO_HASH_RE = Regex("^[0-9a-f]{40}$")

fun defaultDownloadDirectory(projectRoot: Path): Path =
    projectRoot.resolve("services/node/data/downloads").normalize()

fun downloadRelativePath(index: Int): String = "files/$index"

fun checkedInfoHash(infoHash: String): String {
    val hash = infoHash.trim().lowercase()
    if (!INFO_HASH_RE.matches(hash)) {
        throw ApiException(400, "BAD_REQUEST", "info_hash must be 40 hex characters", false)
    }
    return hash
}

@Serializable
enum class DownloadScope {
    @SerialName("all")
    ALL,
    @SerialName("season")
    SEASON,
    @SerialName("episode")
    EPISODE,
}

fun DownloadScope.wireName(): String = when (this) {
    DownloadScope.ALL -> "all"
    DownloadScope.SEASON -> "season"
    DownloadScope.EPISODE -> "episode"
}

data class ListedFile(
    val index: Int,
    val sizeBytes: Long,
    val name: String,
)

fun interface TorrentFileListing {
    fun list(infoHash: String): List<ListedFile>
}

object EmptyTorrentFiles : TorrentFileListing {
    override fun list(infoHash: String): List<ListedFile> = emptyList()
}

data class DownloadCommand(
    val magnet: String,
    val infoHash: String,
    val title: String,
    val scope: DownloadScope,
    val season: Int?,
    val fileIndexes: Set<Int>,
)

data class FileView(
    val index: Int,
    val priority: Int,
    val bytesPresent: Long,
    val sizeBytes: Long,
)

data class TorrentView(
    val infoHash: String,
    val title: String,
    val scope: DownloadScope,
    val season: Int?,
    val progress: Double,
    val savePath: String,
    val seeding: String,
    val files: List<FileView>,
)

data class RemoveResult(
    val infoHash: String,
    val removedTorrent: Boolean,
    val removedIndexes: List<Int>,
    val seeding: String,
)

data class StorageView(
    val freeBytes: Long,
    val savePath: String,
)

@Serializable
data class FileRecord(
    val index: Int,
    val name: String,
    @SerialName("size_bytes") val sizeBytes: Long,
    val priority: Int,
    @SerialName("relative_path") val relativePath: String,
)

@Serializable
data class TorrentRecord(
    @SerialName("info_hash") val infoHash: String,
    val magnet: String,
    val title: String,
    val scope: DownloadScope,
    val season: Int? = null,
    @SerialName("want_all") val wantAll: Boolean = false,
    val files: List<FileRecord> = emptyList(),
)

interface DownloadEngine {
    fun startOrResume(request: DownloadCommand): TorrentView
    fun list(): List<TorrentView>
    fun remove(infoHash: String, fileIndexes: Set<Int>?): RemoveResult
    fun storage(): StorageView
    fun close()
}

interface DownloadDisk {
    val saveDirectory: Path
    fun freeBytes(): Long
    fun readSession(): List<TorrentRecord>
    fun writeSession(torrents: List<TorrentRecord>)
    fun ensureTorrentDir(infoHash: String)
    fun torrentDirectory(infoHash: String): Path
    fun bytesPresent(infoHash: String, relativePath: String): Long
    fun deleteFile(infoHash: String, relativePath: String)
    fun deleteTorrent(infoHash: String)
}

fun progressOf(files: List<FileView>): Double {
    val wanted = files.filter { it.priority > 0 && it.sizeBytes > 0L }
    if (wanted.isEmpty()) return 0.0
    val total = wanted.sumOf { it.sizeBytes }
    if (total <= 0L) return 0.0
    val have = wanted.sumOf { minOf(it.bytesPresent, it.sizeBytes) }
    return have.toDouble() / total.toDouble()
}

fun seedingOf(files: List<FileView>): String {
    val wanted = files.filter { it.priority > 0 }
    val sized = wanted.filter { it.sizeBytes > 0L }
    if (wanted.isNotEmpty() && sized.size < wanted.size) return SEEDING_DOWNLOADING
    if (sized.any { it.bytesPresent < it.sizeBytes }) return SEEDING_DOWNLOADING
    if (sized.isNotEmpty()) return SEEDING_SEEDING
    if (wanted.isEmpty() && files.any { it.bytesPresent > 0L }) return SEEDING_SEEDING
    return SEEDING_DOWNLOADING
}
