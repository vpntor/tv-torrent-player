package tvtp.node.download

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SeedingDownloadEngineTest {
    @Test
    fun productionEngineAddsPrioritizesAndKeepsSeeding() {
        val dir = tempSaveDir()
        val wire = RecordingWire()
        val engine = SeedingDownloadEngine(dir, wire)
        try {
            engine.startOrResume(command(DownloadScope.EPISODE, setOf(1, 2), season = 2))
            assertEquals(listOf("add", "priority:false:[1, 2]", "seed"), wire.calls)
            val view = engine.list().single()
            assertEquals(setOf(1, 2), view.files.map { it.index }.toSet())
            assertTrue(view.files.all { it.priority == FILE_PRIORITY_NORMAL })
            engine.remove(HASH, setOf(1, 2))
            assertEquals("remove:[1, 2]", wire.calls.last())
            assertTrue(engine.list().isEmpty())
        } finally {
            engine.close()
            assertEquals("close", wire.calls.last())
            deleteTree(dir)
        }
    }
}

private class RecordingWire : TorrentWire {
    val calls = mutableListOf<String>()

    override fun add(request: DownloadCommand, saveDirectory: Path) {
        calls += "add"
    }

    override fun prioritize(infoHash: String, wantAll: Boolean, fileIndexes: Set<Int>) {
        calls += "priority:$wantAll:${fileIndexes.sorted()}"
    }

    override fun seed(infoHash: String) {
        calls += "seed"
    }

    override fun remove(infoHash: String, fileIndexes: Set<Int>?) {
        calls += "remove:${fileIndexes?.sorted()}"
    }

    override fun close() {
        calls += "close"
    }
}
