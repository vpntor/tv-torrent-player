package org.tvtorrentplayer.tv.download

internal class LibraryWrites<H : Any> {
    private class Writer<H>(val handle: H) {
        val saved = mutableSetOf<Int>()
        var flushing: Set<Int> = emptySet()
        var started = 0L
    }
    private val writers = mutableMapOf<LibraryKey, Writer<H>>()

    @Synchronized
    fun waiting(key: LibraryKey, handle: H, complete: Set<Int>, now: Long, flush: () -> Unit): Set<Int> {
        val writer = writers[key]?.takeIf { it.handle == handle }
            ?: Writer(handle).also { writers[key] = it }
        writer.saved.retainAll(complete)
        writer.flushing = writer.flushing.intersect(complete)
        val pending = complete - writer.saved

        if (pending.isNotEmpty() && (writer.flushing.isEmpty() || now - writer.started >= 30_000)) {
            writer.flushing = pending
            writer.started = now
            flush()
        }
        return pending
    }

    @Synchronized
    fun flushed(key: LibraryKey, handle: H): Boolean {
        val writer = writers[key]?.takeIf { it.handle == handle } ?: return false
        if (writer.flushing.isEmpty()) return false
        writer.saved.addAll(writer.flushing)
        writer.flushing = emptySet()
        return true
    }

    @Synchronized fun remove(key: LibraryKey) { writers.remove(key) }
    @Synchronized fun clear() = writers.clear()
}
