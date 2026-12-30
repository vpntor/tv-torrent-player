package tvtp.node.routes

import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import tvtp.node.http.ApiJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class HealthResponseTest {

    @Test
    fun encodesHealthFieldsRoundTripsAndOmitsSecrets() {
        val response = HealthResponse(
            status = "degraded",
            api_version = "1",
            prompt_version = "v2",
            rutracker = "unreachable",
            rutracker_logged_in = false,
            llm = "not_configured",
            vpn = "down",
            cache_records = 0,
            uptime_s = 3L,
        )

        val encoded = ApiJson.encodeToString(response)
        val root = ApiJson.parseToJsonElement(encoded).jsonObject

        assertEquals("degraded", root.getValue("status").jsonPrimitive.content)
        assertEquals("1", root.getValue("api_version").jsonPrimitive.content)
        assertEquals("v2", root.getValue("prompt_version").jsonPrimitive.content)
        assertEquals("unreachable", root.getValue("rutracker").jsonPrimitive.content)
        assertEquals("false", root.getValue("rutracker_logged_in").jsonPrimitive.content)
        assertEquals("not_configured", root.getValue("llm").jsonPrimitive.content)
        assertEquals("down", root.getValue("vpn").jsonPrimitive.content)
        assertEquals("0", root.getValue("cache_records").jsonPrimitive.content)
        assertEquals("3", root.getValue("uptime_s").jsonPrimitive.content)

        for (secret in listOf("cookie", "clearance", "user_agent", "password", "gemini", "openai")) {
            assertFalse(root.containsKey(secret), secret)
        }

        val decoded = ApiJson.decodeFromString<HealthResponse>(encoded)
        assertEquals("degraded", decoded.status)
        assertEquals("1", decoded.api_version)
        assertEquals("v2", decoded.prompt_version)
        assertEquals("unreachable", decoded.rutracker)
        assertEquals(false, decoded.rutracker_logged_in)
        assertEquals("not_configured", decoded.llm)
        assertEquals("down", decoded.vpn)
        assertEquals(0, decoded.cache_records)
        assertEquals(3L, decoded.uptime_s)
    }
}
