package org.tvtorrentplayer.tv.vpn

import java.net.InetSocketAddress
import java.net.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchProxyTest {

    @Test
    fun searchProxyHomeNodeIsNoProxy() {
        val result = searchProxy(RuTrackerPath.HOME_NODE, UpstreamType.SOCKS5, "192.0.2.10", 1080)
        assertSame(Proxy.NO_PROXY, result)
    }

    @Test
    fun searchProxyTun2SocksIsNoProxy() {
        val result = searchProxy(RuTrackerPath.TUN2SOCKS, UpstreamType.HTTP, "192.0.2.10", 8080)
        assertSame(Proxy.NO_PROXY, result)
    }

    @Test
    fun searchProxySocksTrimsHost() {
        assertUnresolved(
            searchProxy(RuTrackerPath.PROXY, UpstreamType.SOCKS5, " 192.0.2.10 ", 1080),
            Proxy.Type.SOCKS,
            "192.0.2.10",
            1080,
        )
    }

    @Test
    fun searchProxyHttpUnresolved() {
        assertUnresolved(
            searchProxy(RuTrackerPath.PROXY, UpstreamType.HTTP, "192.0.2.10", 8080),
            Proxy.Type.HTTP,
            "192.0.2.10",
            8080,
        )
    }

    @Test
    fun searchProxyEmptyHostIsNull() {
        assertNull(searchProxy(RuTrackerPath.PROXY, UpstreamType.SOCKS5, "", 1080))
    }

    @Test
    fun searchProxyBlankHostIsNull() {
        assertNull(searchProxy(RuTrackerPath.PROXY, UpstreamType.SOCKS5, "  ", 1080))
    }

    @Test
    fun searchProxyPortZeroIsNull() {
        assertNull(searchProxy(RuTrackerPath.PROXY, UpstreamType.HTTP, "192.0.2.10", 0))
    }

    @Test
    fun searchProxyPort65536IsNull() {
        assertNull(searchProxy(RuTrackerPath.PROXY, UpstreamType.HTTP, "192.0.2.10", 65536))
    }

    @Test
    fun searchProxySocksPortOne() {
        assertUnresolved(
            searchProxy(RuTrackerPath.PROXY, UpstreamType.SOCKS5, "192.0.2.10", 1),
            Proxy.Type.SOCKS,
            "192.0.2.10",
            1,
        )
    }

    @Test
    fun searchProxyHttpPort65535() {
        assertUnresolved(
            searchProxy(RuTrackerPath.PROXY, UpstreamType.HTTP, "192.0.2.10", 65535),
            Proxy.Type.HTTP,
            "192.0.2.10",
            65535,
        )
    }

    @Test
    fun httpAuthorizationBasic() {
        assertEquals(
            "Basic dTpw",
            httpProxyAuthorizationValue(UpstreamType.HTTP, "u", "p"),
        )
    }

    @Test
    fun httpAuthorizationEmptyUserIsNull() {
        assertNull(httpProxyAuthorizationValue(UpstreamType.HTTP, "", "p"))
    }

    @Test
    fun httpAuthorizationEmptyPasswordIsNull() {
        assertNull(httpProxyAuthorizationValue(UpstreamType.HTTP, "u", ""))
    }

    @Test
    fun httpAuthorizationBlankUserIsNull() {
        assertNull(httpProxyAuthorizationValue(UpstreamType.HTTP, " ", "p"))
    }

    @Test
    fun httpAuthorizationTrimsUserAndPassword() {
        assertEquals(
            "Basic dTpw",
            httpProxyAuthorizationValue(UpstreamType.HTTP, " u ", " p "),
        )
    }

    @Test
    fun httpAuthorizationBlankPasswordIsNull() {
        assertNull(httpProxyAuthorizationValue(UpstreamType.HTTP, "u", " "))
    }

    @Test
    fun socksAuthorizationIsNull() {
        assertNull(httpProxyAuthorizationValue(UpstreamType.SOCKS5, "u", "p"))
    }

    @Test
    fun proxyReadyConsentedHoldingRunningStops() {
        assertStopped(
            orchestratorDecision(
                OrchestratorInput(
                    path = PathKind.PROXY,
                    upstreamReady = true,
                    consentGranted = true,
                    serviceHoldingTun = true,
                    tun2SocksRunning = true,
                ),
            ),
        )
    }

    @Test
    fun proxyNotReadyWithoutConsentStops() {
        assertStopped(
            orchestratorDecision(
                OrchestratorInput(
                    path = PathKind.PROXY,
                    upstreamReady = false,
                    consentGranted = false,
                    serviceHoldingTun = false,
                    tun2SocksRunning = false,
                ),
            ),
        )
    }

    private fun assertUnresolved(proxy: Proxy?, type: Proxy.Type, host: String, port: Int) {
        val address = proxy!!.address() as InetSocketAddress
        assertEquals(type, proxy.type())
        assertTrue(address.isUnresolved)
        assertEquals(host, address.hostString)
        assertEquals(port, address.port)
    }

    private fun assertStopped(decision: OrchestratorDecision) {
        assertFalse(decision.requestConsent)
        assertFalse(decision.startService)
        assertTrue(decision.stopService)
        assertFalse(decision.startTun2Socks)
        assertTrue(decision.stopTun2Socks)
        assertFalse(decision.tunnelUp)
    }
}
