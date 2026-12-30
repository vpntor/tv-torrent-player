package tvtp.node.download

import tvtp.node.util.ApiException

class DownloadLibrary(
    private val listing: TorrentFileListing,
    private val disk: DownloadDisk,
) : DownloadEngine {
    private val lock = Any()
    private val torrents = linkedMapOf<String, TorrentRecord>()

    init {
        for (record in disk.readSession()) {
            torrents[record.infoHash] = record
        }
    }

    override fun startOrResume(request: DownloadCommand): TorrentView = synchronized(lock) {
        val hash = checkedInfoHash(request.infoHash)
        val existing = torrents[hash]
        val merged = mergeFiles(hash, existing, request)
        val record = TorrentRecord(
            infoHash = hash,
            magnet = request.magnet,
            title = request.title,
            scope = request.scope,
            season = request.season,
            wantAll = request.scope == DownloadScope.ALL,
            files = applyPriorities(merged, request),
        )
        torrents[hash] = record
        disk.ensureTorrentDir(hash)
        persist()
        view(record)
    }

    override fun list(): List<TorrentView> = synchronized(lock) {
        var changed = false
        val views = ArrayList<TorrentView>(torrents.size)
        for (record in torrents.values) {
            val reconciled = reconcile(record)
            if (reconciled != record.files) {
                val updated = record.copy(files = reconciled)
                torrents[record.infoHash] = updated
                changed = true
                views.add(view(updated))
            } else {
                views.add(view(record))
            }
        }
        if (changed) persist()
        views
    }

    override fun remove(infoHash: String, fileIndexes: Set<Int>?): RemoveResult = synchronized(lock) {
        val hash = checkedInfoHash(infoHash)
        val record = torrents[hash]
            ?: throw ApiException(404, "DOWNLOAD_NOT_FOUND", "Download not found", false)
        if (fileIndexes == null) {
            val indexes = record.files.map { it.index }.sorted()
            disk.deleteTorrent(hash)
            torrents.remove(hash)
            persist()
            return RemoveResult(hash, removedTorrent = true, removedIndexes = indexes, seeding = SEEDING_STOPPED)
        }
        if (fileIndexes.isEmpty()) {
            throw ApiException(400, "BAD_REQUEST", "fileIndexes is empty", false)
        }
        val known = record.files.map { it.index }.toSet()
        if (fileIndexes.any { it !in known }) {
            throw ApiException(400, "BAD_REQUEST", "fileIndexes not in this torrent", false)
        }
        for (index in fileIndexes) {
            val file = record.files.first { it.index == index }
            disk.deleteFile(hash, file.relativePath)
        }
        val updatedFiles = record.files.map { file ->
            if (file.index in fileIndexes) file.copy(priority = FILE_PRIORITY_SKIP) else file
        }
        val stillWanted = updatedFiles.any { it.priority > 0 }
        val stillHeld = updatedFiles.any { disk.bytesPresent(hash, it.relativePath) > 0L }
        if (!stillWanted && !stillHeld) {
            disk.deleteTorrent(hash)
            torrents.remove(hash)
            persist()
            return RemoveResult(
                infoHash = hash,
                removedTorrent = true,
                removedIndexes = fileIndexes.sorted(),
                seeding = SEEDING_STOPPED,
            )
        }
        val updated = record.copy(wantAll = false, files = updatedFiles)
        torrents[hash] = updated
        persist()
        RemoveResult(
            infoHash = hash,
            removedTorrent = false,
            removedIndexes = fileIndexes.sorted(),
            seeding = seedingOf(viewsOf(hash, updated.files)),
        )
    }

    override fun storage(): StorageView = synchronized(lock) {
        StorageView(
            freeBytes = disk.freeBytes(),
            savePath = disk.saveDirectory.toAbsolutePath().normalize().toString(),
        )
    }

    override fun close() {
        synchronized(lock) {
            persist()
        }
    }

    private fun persist() {
        disk.writeSession(torrents.values.toList())
    }

    private fun mergeFiles(
        hash: String,
        existing: TorrentRecord?,
        request: DownloadCommand,
    ): List<FileRecord> {
        val byIndex = linkedMapOf<Int, FileRecord>()
        existing?.files?.forEach { byIndex[it.index] = it }
        for (listed in listing.list(hash)) {
            val prior = byIndex[listed.index]
            byIndex[listed.index] = FileRecord(
                index = listed.index,
                name = listed.name.ifBlank { prior?.name ?: "file-${listed.index}" },
                sizeBytes = if (listed.sizeBytes > 0L) listed.sizeBytes else prior?.sizeBytes ?: 0L,
                priority = prior?.priority ?: FILE_PRIORITY_SKIP,
                relativePath = downloadRelativePath(listed.index),
            )
        }
        for (index in request.fileIndexes) {
            if (index in byIndex) continue
            byIndex[index] = FileRecord(
                index = index,
                name = "file-$index",
                sizeBytes = 0L,
                priority = FILE_PRIORITY_SKIP,
                relativePath = downloadRelativePath(index),
            )
        }
        return byIndex.values.sortedBy { it.index }
    }

    private fun applyPriorities(files: List<FileRecord>, request: DownloadCommand): List<FileRecord> {
        return files.map { file ->
            val priority = when (request.scope) {
                DownloadScope.ALL -> FILE_PRIORITY_NORMAL
                DownloadScope.SEASON, DownloadScope.EPISODE ->
                    if (file.index in request.fileIndexes) FILE_PRIORITY_NORMAL else FILE_PRIORITY_SKIP
            }
            file.copy(priority = priority)
        }
    }

    private fun reconcile(record: TorrentRecord): List<FileRecord> {
        val byIndex = record.files.associateBy { it.index }.toMutableMap()
        var changed = false
        for (listed in listing.list(record.infoHash)) {
            val prior = byIndex[listed.index]
            val priority = when {
                record.wantAll -> FILE_PRIORITY_NORMAL
                prior != null -> prior.priority
                else -> FILE_PRIORITY_SKIP
            }
            val next = FileRecord(
                index = listed.index,
                name = listed.name.ifBlank { prior?.name ?: "file-${listed.index}" },
                sizeBytes = if (listed.sizeBytes > 0L) listed.sizeBytes else prior?.sizeBytes ?: 0L,
                priority = priority,
                relativePath = downloadRelativePath(listed.index),
            )
            if (prior != next) changed = true
            byIndex[listed.index] = next
        }
        if (!changed && byIndex.size == record.files.size) return record.files
        return byIndex.values.sortedBy { it.index }
    }

    private fun view(record: TorrentRecord): TorrentView {
        val files = viewsOf(record.infoHash, record.files)
        return TorrentView(
            infoHash = record.infoHash,
            title = record.title,
            scope = record.scope,
            season = record.season,
            progress = progressOf(files),
            savePath = disk.torrentDirectory(record.infoHash).toAbsolutePath().normalize().toString(),
            seeding = seedingOf(files),
            files = files,
        )
    }

    private fun viewsOf(infoHash: String, files: List<FileRecord>): List<FileView> {
        return files.map { file ->
            FileView(
                index = file.index,
                priority = file.priority,
                bytesPresent = disk.bytesPresent(infoHash, file.relativePath),
                sizeBytes = file.sizeBytes,
            )
        }
    }
}
