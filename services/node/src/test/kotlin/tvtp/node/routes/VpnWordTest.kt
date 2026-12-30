package tvtp.node.routes

import kotlin.test.Test
import kotlin.test.assertEquals

class VpnWordTest {

    @Test
    fun upWhenOutputContainsConnected() {
        assertEquals("up", vpnWord("VPN connected", 1))
    }

    @Test
    fun upWhenOutputContainsUp() {
        assertEquals("up", vpnWord("status: up", 1))
    }

    @Test
    fun downWhenOutputContainsDown() {
        assertEquals("down", vpnWord("status: down", 1))
    }

    @Test
    fun downWhenOutputContainsInactive() {
        assertEquals("down", vpnWord("service inactive", 1))
    }

    @Test
    fun upWhenExitCodeIsZeroAndOutputIsEmpty() {
        assertEquals("up", vpnWord("", 0))
    }

    @Test
    fun unknownWhenNonsenseWordAndExitIsNonZero() {
        assertEquals("unknown", vpnWord("nonsense", 1))
    }
}
