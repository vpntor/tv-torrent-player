package org.tvtorrentplayer.tv.download

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

internal object LibraryDeletion {
    fun remove(entry: LibraryEntry, drop: Set<Int>): Boolean {
        val dir = File(entry.savePath)
        val home = dir.parentFile ?: return false
        val library = home.parentFile ?: return false
        if (dir.name != "files" || home.name != entry.infoHash || library.name != "library") return false
        if (entry.infoHash.isBlank() || entry.infoHash == "." || entry.infoHash == "..") return false
        val selected = entry.files.filter { it.index in drop }
        if (selected.isEmpty()) return false
        return try {
            if (Files.isSymbolicLink(library.toPath()) || Files.isSymbolicLink(home.toPath()) ||
                Files.isSymbolicLink(dir.toPath())) return false
            if (selected.size == entry.files.size) {

                val torrent = home.toPath()
                if (!Files.notExists(torrent, LinkOption.NOFOLLOW_LINKS)) Files.walkFileTree(torrent, removeTree)
                Files.notExists(torrent, LinkOption.NOFOLLOW_LINKS)
            } else {
                val root = dir.canonicalFile
                val paths = selected.flatMap { TorrentParts.paths(root, it) }
                if (paths.any { it.canonicalFile != it || it == root || !it.startsWith(root) }) return false
                for (path in paths) Files.deleteIfExists(path.toPath())
                paths.all { Files.notExists(it.toPath(), LinkOption.NOFOLLOW_LINKS) }
            }
        } catch (_: IOException) {
            false
        }
    }

    private val removeTree = object : SimpleFileVisitor<Path>() {
        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
            Files.deleteIfExists(file)
            return FileVisitResult.CONTINUE
        }

        override fun postVisitDirectory(dir: Path, error: IOException?): FileVisitResult {
            if (error != null) throw error
            Files.deleteIfExists(dir)
            return FileVisitResult.CONTINUE
        }
    }
}
