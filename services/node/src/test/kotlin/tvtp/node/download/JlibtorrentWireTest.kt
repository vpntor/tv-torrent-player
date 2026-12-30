package tvtp.node.download

import com.frostwire.jlibtorrent.TorrentBuilder
import com.frostwire.jlibtorrent.TorrentInfo
import java.nio.file.Files
import kotlin.io.path.exists
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JlibtorrentWireTest {
    @Test
    fun downloadsListUsesVerifiedPiecesAndWholeRemovalRetiresTheTorrent() {
        val root = tempSaveDir()
        val wire = JlibtorrentWire(listenInterfaces = "127.0.0.1:0", enableDht = false)
        val engine = SeedingDownloadEngine(root, wire)
        try {
            val source = Files.write(root.resolve("film.mkv"), ByteArray(32768) { it.toByte() })
            val built = TorrentBuilder().path(source.toFile()).pieceSize(16_384)
                .setPrivate(true).flags(TorrentBuilder.V1_ONLY).generate()
            val info = TorrentInfo(built.entry().bencode())
            val hash = info.infoHashV1().toHex().lowercase()
            val dir = Files.createDirectory(root.resolve(hash))
            Files.move(source, dir.resolve(source.fileName))
            wire.addTorrent(info, dir)
            engine.startOrResume(DownloadCommand("magnet:?xt=urn:btih:$hash", hash, "Film",
                DownloadScope.ALL, null, setOf(0)))
            for (i in 1..50) {
                if (wire.isSeeding(hash)) break
                Thread.sleep(100)
            }
            assertTrue(wire.isSeeding(hash))
            val row = engine.list().single()
            assertEquals(32768L, row.files.single().bytesPresent)
            assertEquals(1.0, row.progress)
            assertEquals(SEEDING_SEEDING, row.seeding)
            assertTrue(engine.remove(hash, null).removedTorrent)
            assertTrue(engine.list().isEmpty())
            assertFalse(dir.exists())
        } finally {
            engine.close()
            deleteTree(root)
        }
    }

    @Test
    fun realSessionAddsTinyTorrentSetsPrioritiesSeedsThenStops() {
        val root = tempSaveDir()
        val wire = JlibtorrentWire(listenInterfaces = "127.0.0.1:0", enableDht = false)
        try {
            val bundle = root.resolve("bundle")
            Files.createDirectories(bundle)
            Files.write(bundle.resolve("keep.bin"), byteArrayOf(1, 2, 3, 4))
            Files.write(bundle.resolve("skip.bin"), byteArrayOf(5, 6, 7, 8))
            val built = TorrentBuilder()
                .path(bundle.toFile())
                .pieceSize(16_384)
                .setPrivate(true)
                .flags(TorrentBuilder.V1_ONLY)
                .generate()
            val info = TorrentInfo(built.entry().bencode())
            val hash = info.infoHashV1().toHex().lowercase()
            val files = info.files()
            val keep = (0 until files.numFiles()).first { files.filePath(it).contains("keep.bin") }
            val skip = (0 until files.numFiles()).first { files.filePath(it).contains("skip.bin") }

            wire.addTorrent(info, root)
            wire.prioritize(hash, wantAll = false, fileIndexes = setOf(keep))
            wire.seed(hash)
            assertTrue(wire.isSessionRunning())

            for (i in 1..40) {
                if (wire.isSeeding(hash) &&
                    wire.filePrioritySwig(hash, keep) == FILE_PRIORITY_NORMAL &&
                    wire.filePrioritySwig(hash, skip) == FILE_PRIORITY_SKIP
                ) break
                Thread.sleep(100)
            }
            assertEquals(FILE_PRIORITY_NORMAL, wire.filePrioritySwig(hash, keep))
            assertEquals(FILE_PRIORITY_SKIP, wire.filePrioritySwig(hash, skip))
            assertTrue(wire.isSeeding(hash), "wanted file did not reach seeding")
            wire.remove(hash, null)
            wire.close()
            assertFalse(wire.isSessionRunning())
            assertFalse(bundle.exists())
        } finally {
            wire.close()
            deleteTree(root)
        }
    }

    @Test
    fun magnetAddIsCancelledWithoutLeavingTheSessionRunning() {
        val dir = tempSaveDir()
        val wire = JlibtorrentWire(listenInterfaces = "127.0.0.1:0", enableDht = false)
        try {
            val request = command(DownloadScope.EPISODE, setOf(1), season = 1)
            wire.add(request, dir.resolve(HASH))
            wire.prioritize(HASH, wantAll = false, fileIndexes = setOf(1))
            wire.seed(HASH)
            assertTrue(wire.isSessionRunning())
            wire.remove(HASH, null)
        } finally {
            wire.close()
            assertFalse(wire.isSessionRunning())
            deleteTree(dir)
        }
    }
}
