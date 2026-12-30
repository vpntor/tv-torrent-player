package tvtp.node.download

import java.nio.file.Path

interface TorrentWire : TorrentFileListing {
    fun add(request: DownloadCommand, saveDirectory: Path)
    fun prioritize(infoHash: String, wantAll: Boolean, fileIndexes: Set<Int>)
    fun seed(infoHash: String)
    fun remove(infoHash: String, fileIndexes: Set<Int>?)
    fun verifiedBytes(infoHash: String): LongArray? = null
    fun close()

    override fun list(infoHash: String): List<ListedFile> = emptyList()
}
