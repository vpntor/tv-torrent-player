package org.tvtorrentplayer.desktop.instance

import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

class InstanceLock(private val file: Path) : AutoCloseable {
    private var channel: FileChannel? = null
    private var held: FileLock? = null

    fun tryAcquire(): Boolean {
        Files.createDirectories(file.parent)
        val opened = FileChannel.open(
            file,
            StandardOpenOption.CREATE,
            StandardOpenOption.WRITE,
        )
        val lock = try {
            opened.tryLock()
        } catch (_: OverlappingFileLockException) {
            null
        }
        if (lock == null) {
            opened.close()
            return false
        }
        channel = opened
        held = lock
        return true
    }

    override fun close() {
        held?.release()
        held = null
        channel?.close()
        channel = null
    }
}
