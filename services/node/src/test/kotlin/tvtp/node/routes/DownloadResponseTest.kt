package tvtp.node.routes

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import tvtp.node.http.ApiJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class DownloadResponseTest {
    @Test
    fun encodesDownloadFieldsAndOmitsSecrets() {
        val response = DownloadItemResponse(
            info_hash = "0123456789abcdef0123456789abcdef01234567",
            title = "Example",
            progress = 0.5,
            save_path = "services/node/data/downloads/0123456789abcdef0123456789abcdef01234567",
            seeding = "downloading",
            scope = "episode",
            season = 2,
            files = listOf(
                DownloadFileResponse(index = 0, priority = 0),
                DownloadFileResponse(index = 1, priority = 4),
            ),
        )
        val encoded = ApiJson.encodeToString(response)
        val root = ApiJson.parseToJsonElement(encoded).jsonObject
        assertEquals("0123456789abcdef0123456789abcdef01234567", root.getValue("info_hash").jsonPrimitive.content)
        assertEquals("Example", root.getValue("title").jsonPrimitive.content)
        assertEquals("0.5", root.getValue("progress").jsonPrimitive.content)
        assertEquals(response.save_path, root.getValue("save_path").jsonPrimitive.content)
        assertEquals("downloading", root.getValue("seeding").jsonPrimitive.content)
        assertEquals("episode", root.getValue("scope").jsonPrimitive.content)
        assertEquals(2, root.getValue("files").jsonArray.size)
        assertOmitsSecrets(encoded)

        val storage = ApiJson.encodeToString(
            StorageResponse(free_bytes = 42L, save_path = "services/node/data/downloads"),
        )
        val storageRoot = ApiJson.parseToJsonElement(storage).jsonObject
        assertEquals("42", storageRoot.getValue("free_bytes").jsonPrimitive.content)
        assertEquals(
            "services/node/data/downloads",
            storageRoot.getValue("save_path").jsonPrimitive.content,
        )
        assertOmitsSecrets(storage)
    }

    private fun assertOmitsSecrets(encoded: String) {
        val lower = encoded.lowercase()
        for (secret in listOf("password", "cookie", "clearance", "api_key", "gemini", "openai", "magnet:")) {
            assertFalse(lower.contains(secret), secret)
        }
    }
}
