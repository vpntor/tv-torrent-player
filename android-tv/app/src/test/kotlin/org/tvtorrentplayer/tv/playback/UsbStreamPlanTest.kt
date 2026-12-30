package org.tvtorrentplayer.tv.playback

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.tvtorrentplayer.tv.download.TorrentParts
import java.io.File

class UsbStreamPlanTest {
    @get:Rule val tmp = TemporaryFolder()
    private val mib = 1L shl 20
    private val gib = 1L shl 30

    @Test fun selectedVideoFitsEvenWhenTheSeasonDoesNot() {
        val selected = 3_903_654_400L
        val season = 80 * gib
        val layout = TorrentParts.fatLayout(selected, season, false)
        val plan = UsbStreamPlan.create(selected, 11 * gib, layout, false, 4 shl 20, season)
        assertEquals(0L, plan.windowAhead)
        assertEquals(16 * mib, plan.partBytes)
        assertEquals(UsbStreamPlan(0), UsbStreamPlan.create(selected, 11 * gib, 0L, true, 4 shl 20, season))
    }

    @Test fun largerVideoUsesAvailableUsbSpaceWithoutRequiringSparseFiles() {
        val film = 15 * gib
        val free = 11 * gib
        val plan = UsbStreamPlan.create(film, free, 0, false, 4 shl 20, film)
        assertEquals(16 * mib, plan.partBytes)
        assertTrue(plan.windowAhead > 10 * gib)
        assertTrue(plan.windowAhead + StorageGuard.downloadReserve(free, true) < free)
    }

    @Test fun noWindowOnAnAlmostFullDriveOrAnIncompatibleLayout() {
        val film = 12 * gib
        assertThrows(UsbPlaybackFailure.InsufficientSpace::class.java) {
            UsbStreamPlan.create(film, 112 * mib, 16 * mib, false, 1 shl 20, film)
        }
        assertThrows(UsbPlaybackFailure.InsufficientSpace::class.java) {
            UsbStreamPlan.create(film, 3 * gib, 0, true, 1 shl 20, film)
        }
        assertThrows(UsbPlaybackFailure.UnsupportedLayout::class.java) {
            UsbStreamPlan.create(film, 22 * gib, null, true, 1 shl 20, film)
        }
    }

    @Test fun unalignedPartsProtectSharedPiecesBothEdgesAndOtherFiles() {
        val slice = PlaybackChain.Slice(2, "film", 60, 0, 3)
        fun part(i: Int, n: Int) = File(tmp.root, TorrentParts.path(i, n)).apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(10))
        }
        val movie = (0..5).map { part(2, it) }
        val other = part(1, 2)
        val metadata = File(tmp.root, "source.torrent").apply { writeText("kept") }
        val holes = mutableSetOf<Int>()
        var flushes = 0
        val blocked = UsbPartEviction.evict(tmp.root, listOf(slice), 10, 4, intArrayOf(0, 5, 15), holes) { false }
        assertEquals(0, blocked)
        assertTrue(movie.all { it.exists() })
        assertTrue(holes.isEmpty())
        val count = UsbPartEviction.evict(tmp.root, listOf(slice), 10, 4, intArrayOf(0, 5, 15), holes) { flushes++; true }

        assertEquals(2, count)
        assertEquals(1, flushes)
        assertEquals(listOf(true, true, true, false, false, true), movie.map { it.exists() })
        assertEquals((8..13).toSet(), holes)
        assertTrue(other.exists())
        assertTrue(metadata.exists())
        assertEquals(0, UsbPartEviction.evict(tmp.root, listOf(slice), 10, 4, intArrayOf(0,5,15), holes) { flushes++; true })
        assertEquals(1, flushes)
    }

    @Test fun allWantedPiecesStayOnDiskThroughForwardAndBackwardSeeks() {
        val size = 762_440_009L
        val available = 320 * mib
        val plan = UsbStreamPlan.create(size, available, 16 * mib, false, mib.toInt(), size)
        val slice = PlaybackChain.Slice(0, "film", size, 0, 107123)
        val slices = listOf(slice)
        val files = (0 until TorrentParts.count(size, plan.partBytes)).map { File(tmp.root, TorrentParts.path(0, it)) }
        files.first().parentFile?.mkdirs()
        val holes = mutableSetOf<Int>()
        var removed = 0
        for (position in listOf(0, 96, 185, 496, 681, 140, 34, 99, 378, 0)) {
            val wanted = PlaybackChain.wantedPieces(position * mib, slices, mib.toInt(), plan.windowAhead)
            val required = wanted.flatMap {
                val range = PlaybackWindow.fileRange(it, slice.torrentOffset, size, mib.toInt())!!
                ((range.first / plan.partBytes).toInt()..(range.last / plan.partBytes).toInt()).toList()
            }.toSet()
            for (index in required) files[index].createNewFile()
            holes.removeAll(wanted.toSet())
            removed += UsbPartEviction.evict(tmp.root, slices, plan.partBytes, mib.toInt(), wanted, holes) { true }
            assertTrue(wanted.none { it in holes })
            assertEquals(required, files.indices.filter { files[it].exists() }.toSet())
            assertTrue(required.size * plan.partBytes <= available - StorageGuard.downloadReserve(available, true))
        }
        assertTrue(removed > 0)
    }
}
