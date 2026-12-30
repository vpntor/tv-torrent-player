package tvtp.node.download

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.exists
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DownloadEngineTest {
    @Test
    fun allScopeWantsEveryFile() {
        val dir = tempSaveDir()
        try {
            val engine = sampleEngine(dir)
            val view = engine.startOrResume(command(DownloadScope.ALL))

            assertEquals(listOf(0, 1, 2, 3), view.files.map { it.index })
            assertTrue(view.files.all { it.priority == FILE_PRIORITY_NORMAL })
            assertEquals(SEEDING_DOWNLOADING, view.seeding)
            assertNoPayloadFiles(dir)
            engine.close()
        } finally {
            deleteTree(dir)
        }
    }

    @Test
    fun episodeScopeWantsOnlyGivenIndexes() {
        val dir = tempSaveDir()
        try {
            val engine = sampleEngine(dir)
            val view = engine.startOrResume(command(DownloadScope.EPISODE, setOf(1, 2), season = 2))

            assertEquals(4, view.files.size)
            assertEquals(
                setOf(1, 2),
                view.files.filter { it.priority == FILE_PRIORITY_NORMAL }.map { it.index }.toSet(),
            )
            assertEquals(
                setOf(0, 3),
                view.files.filter { it.priority == FILE_PRIORITY_SKIP }.map { it.index }.toSet(),
            )
            assertNoPayloadFiles(dir)
            engine.close()
        } finally {
            deleteTree(dir)
        }
    }

    @Test
    fun deleteRemovesThatScope() {
        val dir = tempSaveDir()
        try {
            val engine = sampleEngine(dir)
            engine.startOrResume(command(DownloadScope.EPISODE, setOf(1, 2), season = 2))
            engine.setLocalBytes(HASH, 1, 100)
            engine.setLocalBytes(HASH, 2, 100)
            val before = engine.list().single()
            assertEquals(setOf(1, 2), before.files.filter { it.priority > 0 }.map { it.index }.toSet())

            val removed = engine.remove(HASH, setOf(1, 2))

            assertTrue(removed.removedTorrent)
            assertEquals(listOf(1, 2), removed.removedIndexes)
            assertEquals(SEEDING_STOPPED, removed.seeding)
            assertTrue(engine.list().isEmpty())
            assertEquals(0L, engine.localBytes(HASH, 1))
            assertEquals(0L, engine.localBytes(HASH, 2))
            engine.close()
        } finally {
            deleteTree(dir)
        }
    }

    @Test
    fun deleteWithoutIndexesRemovesWholeTorrent() {
        val dir = tempSaveDir()
        try {
            val engine = sampleEngine(dir)
            engine.startOrResume(command(DownloadScope.ALL))
            engine.setLocalBytes(HASH, 0, 100)
            val removed = engine.remove(HASH, null)
            assertTrue(removed.removedTorrent)
            assertEquals(SEEDING_STOPPED, removed.seeding)
            assertEquals(listOf(0, 1, 2, 3), removed.removedIndexes)
            assertTrue(engine.list().isEmpty())
            assertEquals(0L, engine.localBytes(HASH, 0))
            engine.close()
        } finally {
            deleteTree(dir)
        }
    }

    @Test
    fun storageReportsFreeBytesFromChosenDirectory() {
        val dir = tempSaveDir()
        try {
            val engine = FakeDownloadEngine(dir, emptyMap())
            val storage = engine.storage()
            val usable = dir.toFile().usableSpace
            assertEquals(dir.toAbsolutePath().normalize().toString(), storage.savePath)
            assertFalse(storage.savePath.startsWith("/tmp"))
            assertTrue(storage.savePath.contains("build/download-tests"))
            assertTrue(storage.freeBytes > 0L)
            val delta = kotlin.math.abs(storage.freeBytes - usable)
            assertTrue(delta < 64L * 1024 * 1024, "freeBytes=${storage.freeBytes} usable=$usable")
            engine.close()
        } finally {
            deleteTree(dir)
        }
    }

    @Test
    fun completedWantedFilesKeepSeedingUntilThosePiecesAreDeleted() {
        val dir = tempSaveDir()
        try {
            val engine = sampleEngine(dir)
            engine.startOrResume(command(DownloadScope.EPISODE, setOf(1, 2), season = 3))
            engine.setLocalBytes(HASH, 0, 100)
            engine.setLocalBytes(HASH, 1, 100)
            engine.setLocalBytes(HASH, 2, 100)
            val seeding = engine.list().single()
            assertEquals(SEEDING_SEEDING, seeding.seeding)
            assertEquals(1.0, seeding.progress, 0.0001)
            assertEquals(FILE_PRIORITY_SKIP, seeding.files.single { it.index == 0 }.priority)
            assertEquals(100L, seeding.files.single { it.index == 0 }.bytesPresent)

            val removed = engine.remove(HASH, setOf(0))
            assertFalse(removed.removedTorrent)
            assertEquals(SEEDING_SEEDING, removed.seeding)
            val after = engine.list().single()
            assertEquals(0L, after.files.single { it.index == 0 }.bytesPresent)
            assertEquals(FILE_PRIORITY_NORMAL, after.files.single { it.index == 1 }.priority)
            assertEquals(100L, after.files.single { it.index == 1 }.bytesPresent)
            engine.close()
        } finally {
            deleteTree(dir)
        }
    }

    @Test
    fun diskEngineResumesSessionAndDeleteRemovesEpisodeBytes() {
        val dir = tempSaveDir()
        try {
            val hash = "abcdef0123456789abcdef0123456789abcdef01"
            val listing = MapTorrentFiles(
                mapOf(
                    hash to listOf(
                        ListedFile(0, 4, "skip"),
                        ListedFile(1, 4, "play"),
                    ),
                ),
            )
            val first = DiskDownloadEngine(dir, listing)
            first.startOrResume(
                DownloadCommand(
                    magnet = "magnet:?xt=urn:btih:$hash&dn=Example",
                    infoHash = hash,
                    title = "Episode",
                    scope = DownloadScope.EPISODE,
                    season = 1,
                    fileIndexes = setOf(1),
                ),
            )
            val payload = dir.resolve(hash).resolve(downloadRelativePath(1))
            Files.createDirectories(payload.parent)
            Files.write(payload, byteArrayOf(1, 2, 3, 4))
            first.close()

            val session = Files.readString(dir.resolve("session.json"))
            assertFalse(session.contains("password"))
            assertFalse(session.contains("cookie"))
            assertFalse(session.contains("api_key"))
            assertFalse(session.contains("gemini"))

            val resumed = DiskDownloadEngine(dir, listing)
            val view = resumed.list().single()
            assertEquals(SEEDING_SEEDING, view.seeding)
            assertEquals(1.0, view.progress, 0.0001)
            assertEquals(FILE_PRIORITY_SKIP, view.files.single { it.index == 0 }.priority)
            assertEquals(FILE_PRIORITY_NORMAL, view.files.single { it.index == 1 }.priority)
            val removed = resumed.remove(hash, setOf(1))
            assertTrue(removed.removedTorrent)
            assertEquals(SEEDING_STOPPED, removed.seeding)
            assertFalse(payload.exists())
            assertTrue(resumed.list().isEmpty())
            resumed.close()
        } finally {
            deleteTree(dir)
        }
    }

    @Test
    fun defaultSaveDirectoryIsUnderNodeData() {
        val root = Path(".")
        val dir = defaultDownloadDirectory(root)
        assertEquals(root.resolve("services/node/data/downloads").normalize(), dir)
        assertFalse(dir.startsWith(Path("/tmp")))
        val tmp = System.getProperty("java.io.tmpdir")?.let { Path(it) }
        if (tmp != null) assertFalse(dir.startsWith(tmp))
    }
}

internal const val HASH = "0123456789abcdef0123456789abcdef01234567"

private fun sampleFiles(): List<ListedFile> = listOf(
    ListedFile(0, 100, "ep0.mkv"),
    ListedFile(1, 100, "ep1.mkv"),
    ListedFile(2, 100, "ep2.mkv"),
    ListedFile(3, 100, "ep3.mkv"),
)

private fun sampleEngine(dir: Path): FakeDownloadEngine =
    FakeDownloadEngine(dir, mapOf(HASH to sampleFiles()))

internal fun command(
    scope: DownloadScope,
    indexes: Set<Int> = emptySet(),
    season: Int? = null,
): DownloadCommand = DownloadCommand(
    magnet = "magnet:?xt=urn:btih:$HASH&dn=Example",
    infoHash = HASH,
    title = "Example",
    scope = scope,
    season = season,
    fileIndexes = indexes,
)

internal fun tempSaveDir(): Path {
    val base = Path(System.getProperty("user.dir") ?: ".")
        .resolve("build/download-tests")
        .normalize()
    Files.createDirectories(base)
    return Files.createTempDirectory(base, "save-")
}

private fun assertNoPayloadFiles(dir: Path) {
    if (!dir.exists()) return
    Files.walk(dir).use { walk ->
        walk.filter { Files.isRegularFile(it) }.forEach { path ->
            assertTrue(Files.size(path) < 1024, path.toString())
        }
    }
}
