package org.tvtorrentplayer.tv.download

import org.junit.Assert.*
import org.junit.Test

class LibraryWritesTest {
    private val writes = LibraryWrites<String>()
    private val usb = LibraryKey("same", "/usb/files")
    private val tv = LibraryKey("same", "/tv/files")
    private var requests = 0
    private fun check(key: LibraryKey, id: String, completed: Set<Int>, now: Long = 0L) =
        writes.waiting(key, id, completed, now) { requests++ }

    @Test fun acknowledgementCoversOnlyCompletedFilesForOneHandleOnOneDisk() {
        val first = setOf(2)
        val both = setOf(2, 3)
        assertEquals(first, check(usb, "a", first))
        assertEquals(both, check(usb, "a", both))
        assertEquals(1, requests)
        assertFalse(writes.flushed(tv, "a"))
        assertFalse(writes.flushed(usb, "old"))
        assertTrue(writes.flushed(usb, "a"))
        assertEquals(setOf(3), check(usb, "a", both))
        assertEquals(2, requests)
        assertTrue(writes.flushed(usb, "a"))
        assertTrue(check(usb, "a", both).isEmpty())
        assertFalse(writes.flushed(usb, "a"))
        assertEquals(both, check(tv, "b", both))
        assertEquals(both, check(usb, "replacement", both))
        assertFalse(writes.flushed(usb, "a"))
    }

    @Test fun lateCallbackAfterRecheckOrRemovalCannotRestoreAStaleCompletion() {
        val file = setOf(0)
        check(usb, "a", file)
        check(usb, "a", emptySet())
        assertFalse(writes.flushed(usb, "a"))
        check(usb, "a", file)
        assertTrue(writes.flushed(usb, "a"))
        check(usb, "a", emptySet())
        assertEquals(file, check(usb, "a", file))
        writes.remove(usb)
        assertFalse(writes.flushed(usb, "a"))
    }

    @Test fun missingAlertIsRetriedButPollingDoesNotRepeatedlyReleaseFiles() {
        val file = setOf(1)
        check(usb, "a", file)
        check(usb, "a", file, 29999)
        assertEquals(1, requests)
        assertEquals(file, check(usb, "a", file, 30000))
        assertEquals(2, requests)
        assertTrue(writes.flushed(usb, "a"))
        assertTrue(check(usb, "a", file, 70000).isEmpty())
        assertEquals(2, requests)
        writes.clear()
        assertEquals(file, check(usb, "a", file, 80000))
    }
}
