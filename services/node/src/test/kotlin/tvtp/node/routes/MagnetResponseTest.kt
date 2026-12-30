package tvtp.node.routes

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import tvtp.node.http.ApiJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class MagnetResponseTest {

    @Test
    fun encodesInfoHashExplicitNullTorrentAndOmitsSecrets() {
        val infoHash = "0123456789abcdef0123456789abcdef01234567"
        val response = MagnetResponse(
            url = "https://rutracker.org/forum/viewtopic.php?t=1",
            magnet = "magnet:?xt=urn:btih:$infoHash",
            info_hash = infoHash,
            torrent_base64 = null,
            seeders = 12,
            leechers = 3,
            fetched_at = "2024-01-01T00:00:00Z",
        )

        val encoded = ApiJson.encodeToString(response)
        val root = ApiJson.parseToJsonElement(encoded).jsonObject

        assertEquals(infoHash, root.getValue("info_hash").jsonPrimitive.content)
        assertEquals(JsonNull, root.getValue("torrent_base64"))
        for (secret in listOf("cookie", "clearance", "user_agent", "password")) {
            assertFalse(root.containsKey(secret), secret)
        }

        val decoded = ApiJson.decodeFromString<MagnetResponse>(encoded)
        assertEquals(infoHash, decoded.info_hash)
        assertNull(decoded.torrent_base64)
    }
}
