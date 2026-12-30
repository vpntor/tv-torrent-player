package tvtp.node.cache

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import tvtp.node.NodeConfig
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RecordCacheTest {

    @Test
    fun missingFileReturnsNullAndCachedRecordFollowsPromptVersion() {
        val cacheDir = Files.createTempDirectory("tvtp-record-cache")
        try {
            val cache = RecordCache(config(cacheDir))
            val url = "https://rutracker.org/forum/viewtopic.php?t=3383617"

            assertNull(cache.loadRecord(url, "v2"))

            val body = """
                {
                  "url": "$url",
                  "stored_at": 1794387646,
                  "record": {
                    "url": "$url",
                    "prompt_version": "v2",
                    "clean_title": "Example Title"
                  }
                }
            """.trimIndent()
            val record = Json.parseToJsonElement(body).jsonObject.getValue("record")
            Files.writeString(cacheDir.resolve("${sha256("$url|v2")}.json"), body)
            Files.writeString(cacheDir.resolve("note.txt"), "not a record")

            assertEquals(record, cache.loadRecord(url, "v2"))
            assertNull(cache.loadRecord(url, "v1"))
            assertEquals(1, cache.countRecords())
        } finally {
            cacheDir.toFile().deleteRecursively()
        }
    }

    private fun config(cacheDir: Path) = NodeConfig(
        bindHost = "127.0.0.1",
        port = 1,
        projectRoot = cacheDir,
        normalizerUrl = "http://127.0.0.1:1",
        cacheDir = cacheDir,
        vpnDir = cacheDir.resolve("vpn"),
        promptVersion = "v2",
    )

    private fun sha256(text: String): String {
        val dig = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return dig.joinToString("") { "%02x".format(it) }
    }
}
