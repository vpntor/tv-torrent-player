package org.tvtorrentplayer.desktop.download

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.tvtorrentplayer.desktop.DesktopText

class DownloadsTest {
    private val hash = "0123456789abcdef0123456789abcdef01234567"
    private val secret = "cookie-must-not-appear"

    private val listBody = """
        {
          "downloads": [
            {
              "info_hash": "$hash",
              "title": "Example Show S02",
              "progress": 0.42,
              "save_path": "/data/downloads/$hash",
              "seeding": "downloading",
              "scope": "episode",
              "season": 2,
              "files": [{ "index": 1, "priority": 4 }],
              "magnet": "magnet:?xt=urn:btih:$hash",
              "cookie": "$secret"
            }
          ]
        }
    """.trimIndent()

    private val storageBody = """
        {"free_bytes":128849018880,"save_path":"/data/downloads","cookie":"$secret"}
    """.trimIndent()

    @Test
    fun aListShowsTitleProgressStateAndPath() {
        val snapshot = DownloadList.present(listBody, storageBody)
        assertEquals(DownloadPhase.Ready, snapshot.phase)
        assertEquals(1, snapshot.rows.size)
        val row = snapshot.rows.single()
        assertEquals(hash, row.infoHash)
        assertEquals("Example Show S02", row.title)
        assertEquals("42%", row.progressText)
        assertEquals(DesktopText.downloading, row.stateText)
        assertEquals("/data/downloads/$hash", row.savePath)
        assertEquals("120.0 GB free", snapshot.freeText)
        assertEquals("/data/downloads", snapshot.storagePath)
        assertFalse(row.title.contains(secret))
        assertFalse(snapshot.freeText!!.contains(secret))
    }

    @Test
    fun aFinishedTorrentIsSeeding() {
        val body = listBody.replace("\"downloading\"", "\"seeding\"").replace("0.42", "1.0")
        val row = DownloadList.present(body, storageBody).rows.single()
        assertEquals("100%", row.progressText)
        assertEquals(DesktopText.seeding, row.stateText)
    }

    @Test
    fun anEmptyListKeepsTheFreeSpace() {
        val snapshot = DownloadList.present("""{"downloads":[]}""", storageBody)
        assertEquals(DownloadPhase.Ready, snapshot.phase)
        assertTrue(snapshot.rows.isEmpty())
        assertEquals("120.0 GB free", snapshot.freeText)
    }

    @Test
    fun aBadListIsUnreachableAndABadStorageStillShowsRows() {
        assertEquals(DownloadPhase.Unreachable, DownloadList.present("not json", storageBody).phase)
        assertEquals(DownloadPhase.Unreachable, DownloadList.present(null, storageBody).phase)
        val snapshot = DownloadList.present(listBody, "not json")
        assertEquals(DownloadPhase.Ready, snapshot.phase)
        assertNull(snapshot.freeText)
        assertEquals(1, snapshot.rows.size)
    }

    @Test
    fun aStoppedNodeDoesNotCallTheApi() {
        var calls = 0
        val snapshot = DownloadFetch.load(8765, owned = false, portTaken = false) {
            calls += 1
            listBody
        }
        assertEquals(0, calls)
        assertEquals(DownloadPhase.Stopped, snapshot.phase)
    }

    @Test
    fun aRunningNodeReadsDownloadsAndStorage() {
        val urls = mutableListOf<String>()
        val snapshot = DownloadFetch.load(8765, owned = true, portTaken = true) { url ->
            urls += url
            if (url.endsWith("/storage")) storageBody else listBody
        }
        assertEquals(
            listOf("http://127.0.0.1:8765/downloads", "http://127.0.0.1:8765/storage"),
            urls,
        )
        assertEquals("Example Show S02", snapshot.rows.single().title)
    }

    @Test
    fun deleteNamesTheWholeTorrentAndRefusesABadHash() {
        val urls = mutableListOf<String>()
        assertTrue(DownloadFetch.remove(8765, hash) { urls += it; true })
        assertEquals(listOf("http://127.0.0.1:8765/downloads/$hash"), urls)
        var refused = 0
        assertFalse(DownloadFetch.remove(8765, "nope") { refused += 1; true })
        assertFalse(DownloadFetch.remove(80, hash) { refused += 1; true })
        assertEquals(0, refused)
    }

    @Test
    fun theReservedPortIsNotANode() {
        var calls = 0
        val snapshot = DownloadFetch.load(8766, owned = false, portTaken = true) {
            calls += 1
            listBody
        }
        assertEquals(0, calls)
        assertEquals(DownloadPhase.Stopped, snapshot.phase)
    }
}
