package org.tvtorrentplayer.tv.download

import com.frostwire.jlibtorrent.Priority
import org.junit.Assert.*
import org.junit.Test

class DownloadSelectionTest {
    private val first = LibraryFile(0, "first.mkv", 210, partBytes = 128, firstPart = 0)
    private val second = LibraryFile(1, "second.mkv", 270, partBytes = 128, firstPart = 2)
    private val third = LibraryFile(2, "third.mkv", 320, partBytes = 128, firstPart = 5)

    private fun pieces(selection: DownloadSelection) = selection.priorities(
        count = 8, pieceLength = 100, fileCount = 3,
        offsetOf = { longArrayOf(0, 210, 480)[it] },
        sizeOf = { longArrayOf(210, 270, 320)[it] },
    )

    @Test fun splitEpisodeSurvivesHandoffAndRepeatedSeeksWithoutSelectingTheSeason() {
        val selection = DownloadSelection(listOf(first, second), setOf(first.index))
        assertEquals(setOf(0, 1), selection.indexes)
        assertTrue(selection.hasBackground)
        val initial = pieces(selection)
        assertEquals(listOf(2, 3, 4), initial.indices.filter { initial[it] == Priority.NORMAL })
        initial[0] = Priority.SEVEN
        initial[2] = Priority.SIX
        val seek = pieces(selection)
        assertEquals(Priority.IGNORE, seek[0])
        assertEquals(Priority.NORMAL, seek[2])
        assertEquals(Priority.NORMAL, seek[4])
        assertEquals(Priority.IGNORE, seek[5])
        assertTrue(Priority.NORMAL.value() < Priority.TWO.value())
    }

    @Test fun playbackWithoutSavedSiblingsKeepsItsOwnWindow() {
        val stream = DownloadSelection(emptyList(), setOf(1))
        val single = DownloadSelection(listOf(second), setOf(1))
        for (selection in listOf(stream, single)) {
            assertEquals(setOf(1), selection.indexes)
            assertFalse(selection.hasBackground)
            assertTrue(pieces(selection).all { it == Priority.IGNORE })
        }
    }

    @Test fun subtitleAndMultiFileTitleKeepTheOtherSavedFiles() {
        val selection = DownloadSelection(listOf(first, second, third), setOf(1, 2), subtitle = 3)
        assertEquals(setOf(0, 1, 2, 3), selection.indexes)
        val base = pieces(selection)
        assertEquals(listOf(0, 1, 2), base.indices.filter { base[it] == Priority.NORMAL })
    }

    @Test fun libraryRestoresAllAndOnlySavedRanges() {
        val base = pieces(DownloadSelection(listOf(first, third)))
        assertEquals(listOf(0, 1, 2, 4, 5, 6, 7), base.indices.filter { base[it] == Priority.NORMAL })
    }

    @Test fun partiallyReservedSiblingStaysInsideItsStorageBudget() {
        val mib = 1024L * 1024L
        val capped = LibraryFile(1, "capped.mkv", 800 * mib, storeBytes = 128 * mib, resumeByte = 400 * mib)
        val selection = DownloadSelection(listOf(capped), setOf(0))
        val base = selection.priorities(1024, mib.toInt(), 2, { 12 * mib }, { capped.sizeBytes })
        val expected = PlaybackDownload.prefixPieces(12 * mib, capped.sizeBytes, mib.toInt(), capped.resumeByte, capped.storeBytes)
        assertEquals(expected.toList(), base.indices.filter { base[it] != Priority.IGNORE })
        assertEquals(Priority.NORMAL, base[412])
        assertEquals(Priority.IGNORE, base[200])
        assertEquals(Priority.IGNORE, base[700])
    }

    @Test fun lateAdmissionCanOnlyAppendToTheCurrentWriter() {
        val saved = listOf(first, second)
        assertTrue(saved.canExtendDuringPlayback(saved + third))
        assertFalse(saved.canExtendDuringPlayback(listOf(first, third)))
        assertFalse(saved.canExtendDuringPlayback(saved + third.copy(partBytes = 0L)))
        val regular = listOf(first.copy(partBytes = 0L))
        val partial = second.copy(partBytes = 0L, storeBytes = 110)
        assertFalse(regular.canExtendDuringPlayback(regular + partial))
        assertTrue(listOf(partial).canExtendDuringPlayback(regular + partial))
        assertFalse(listOf(partial).canExtendDuringPlayback(regular + partial.copy(resumeByte = 72)))
    }
}
