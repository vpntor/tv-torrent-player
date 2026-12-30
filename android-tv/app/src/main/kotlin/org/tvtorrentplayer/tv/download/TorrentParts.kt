package org.tvtorrentplayer.tv.download

import com.frostwire.jlibtorrent.FileStorage
import com.frostwire.jlibtorrent.Priority
import com.frostwire.jlibtorrent.TorrentInfo
import com.frostwire.jlibtorrent.swig.file_storage
import java.io.File

object TorrentParts {
    const val FAT_LIMIT = 1L shl 32
    const val PART_BYTES = 128L * 1024 * 1024
    private const val MAX_PARTS = 100_000
    private const val SMALL_PART_BYTES = 16L * 1024 * 1024

    fun fatLayout(largest: Long, totalBytes: Long, v2: Boolean): Long? = when {
        v2 && largest >= FAT_LIMIT -> null
        v2 || largest <= SMALL_PART_BYTES -> 0L
        totalBytes > (128L shl 30) -> PART_BYTES
        else -> SMALL_PART_BYTES
    }

    fun count(bytes: Long, partBytes: Long): Int {
        if (partBytes == 0L || bytes == 0L) return 1
        require(bytes > 0 && partBytes in 1 until FAT_LIMIT)
        val n = (bytes - 1L) / partBytes + 1L
        require(n <= MAX_PARTS)
        return n.toInt()
    }

    fun path(index: Int, part: Int) = "parts/$index/$part.bin"

    fun paths(root: File, file: LibraryFile): List<File> {
        if (file.partBytes == 0L) return listOf(File(root, file.relativePath))
        return List(count(file.sizeBytes, file.partBytes)) { File(root, path(file.index, it)) }
    }

    fun onDisk(info: TorrentInfo, partBytes: Long): TorrentInfo {
        if (partBytes == 0L) return info
        require(!info.swig().v2())
        val physical = FileStorage(file_storage())
        val logical = info.files()
        for (i in 0 until logical.numFiles()) {
            val size = logical.fileSize(i)
            val n = count(size, partBytes)
            require(physical.numFiles() <= MAX_PARTS - n)
            for (part in 0 until n) {
                val length = minOf(partBytes, size - part * partBytes)
                val name = path(i, part)
                if (logical.padFileAt(i)) physical.addFile(name, length, FileStorage.FLAG_PAD_FILE)
                else physical.addFile(name, length)
            }
        }
        require(physical.totalSize() == logical.totalSize())
        val mapped = TorrentInfo(info.bencode())
        require(mapped.infoHashV1().toString() == info.infoHashV1().toString())

        val expectedFiles = physical.numFiles()
        physical.swig().set_piece_length(info.pieceLength())
        physical.swig().set_num_pieces(info.numPieces())
        mapped.files().swig().swap(physical.swig())
        check(mapped.totalSize() == info.totalSize() && mapped.numPieces() == info.numPieces())
        check(mapped.infoHashV1().toString() == info.infoHashV1().toString())
        check(mapped.numFiles() == expectedFiles && mapped.files().filePath(0) == path(0, 0))
        return mapped
    }

    fun starts(sizes: LongArray, partBytes: Long): IntArray {
        val offsets = IntArray(sizes.size + 1)
        for (i in sizes.indices) {
            offsets[i + 1] = offsets[i] + count(sizes[i], partBytes)
            require(offsets[i + 1] <= MAX_PARTS)
        }
        return offsets
    }

    fun starts(info: TorrentInfo, partBytes: Long): IntArray {
        val storage = info.files()
        if (partBytes == 0L) return IntArray(storage.numFiles() + 1) { it }
        return starts(LongArray(storage.numFiles()) { storage.fileSize(it) }, partBytes)
    }

    fun priorities(info: TorrentInfo, indexes: Collection<Int>, partBytes: Long): Array<Priority> {
        val offsets = starts(info, partBytes)
        val priorities = Priority.array(Priority.IGNORE, offsets.last())
        for (index in indexes) {
            if (index < 0 || index >= offsets.lastIndex) continue
            for (i in offsets[index] until offsets[index + 1]) priorities[i] = Priority.NORMAL
        }
        return priorities
    }
}
