package tvtp.node.routes

import kotlin.test.Test
import kotlin.test.assertEquals

class HealthGradeTest {

    @Test
    fun okWhenVpnUpLlmOkAndRutrackerOk() {
        assertEquals("ok", healthStatus(vpn = "up", llm = "ok", rutracker = "ok"))
    }

    @Test
    fun degradedWhenVpnIsDown() {
        assertEquals("degraded", healthStatus(vpn = "down", llm = "ok", rutracker = "ok"))
    }

    @Test
    fun degradedWhenLlmIsUnavailable() {
        assertEquals("degraded", healthStatus(vpn = "up", llm = "unavailable", rutracker = "ok"))
    }

    @Test
    fun degradedWhenRutrackerIsAuthRequired() {
        assertEquals("degraded", healthStatus(vpn = "up", llm = "ok", rutracker = "auth_required"))
    }

    @Test
    fun degradedWhenAnyValueIsBlank() {
        assertEquals("degraded", healthStatus(vpn = "", llm = "ok", rutracker = "ok"))
        assertEquals("degraded", healthStatus(vpn = "up", llm = "", rutracker = "ok"))
        assertEquals("degraded", healthStatus(vpn = "up", llm = "ok", rutracker = ""))
    }
}
