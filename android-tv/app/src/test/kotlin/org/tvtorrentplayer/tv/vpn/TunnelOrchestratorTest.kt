package org.tvtorrentplayer.tv.vpn

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TunnelOrchestratorTest {

    @Test
    fun homeNodeHoldingAndRunningStops() {
        val decision = orchestratorDecision(
            OrchestratorInput(
                path = PathKind.HOME_NODE,
                upstreamReady = true,
                consentGranted = true,
                serviceHoldingTun = true,
                tun2SocksRunning = true,
            ),
        )
        assertStopped(decision)
    }

    @Test
    fun proxyReadyAndConsentedStops() {
        val decision = orchestratorDecision(
            OrchestratorInput(
                path = PathKind.PROXY,
                upstreamReady = true,
                consentGranted = true,
                serviceHoldingTun = true,
                tun2SocksRunning = true,
            ),
        )
        assertStopped(decision)
    }

    @Test
    fun tun2socksBlankHostStopsWithoutConsent() {
        assertFalse(upstreamReady("  ", 1080, "", ""))
        val decision = orchestratorDecision(
            OrchestratorInput(
                path = PathKind.TUN2SOCKS,
                upstreamReady = false,
                consentGranted = true,
                serviceHoldingTun = true,
                tun2SocksRunning = true,
            ),
        )
        assertStopped(decision)
        assertFalse(decision.requestConsent)
    }

    @Test
    fun tun2socksPortZeroIsNotReady() {
        assertFalse(upstreamReady("10.0.0.1", 0, "", ""))
    }

    @Test
    fun tun2socksPort65536IsNotReady() {
        assertFalse(upstreamReady("10.0.0.1", 65536, "", ""))
    }

    @Test
    fun usernameWithoutPasswordIsNotReady() {
        assertFalse(upstreamReady("10.0.0.1", 1080, "ada", ""))
    }

    @Test
    fun emptyCredentialsAreReady() {
        assertTrue(upstreamReady("10.0.0.1", 1080, "", ""))
    }

    @Test
    fun blankCredentialsAreReady() {
        assertTrue(upstreamReady("10.0.0.1", 1080, " ", " "))
    }

    @Test
    fun bothCredentialsAreReady() {
        assertTrue(upstreamReady("10.0.0.1", 1080, "ada", "secret"))
    }

    @Test
    fun tun2socksReadyWithoutConsentRequestsConsent() {
        val decision = readyDecision(
            consentGranted = false,
            serviceHoldingTun = true,
            tun2SocksRunning = true,
        )
        assertTrue(decision.requestConsent)
        assertFalse(decision.startService)
        assertTrue(decision.stopService)
        assertFalse(decision.startTun2Socks)
        assertTrue(decision.stopTun2Socks)
        assertFalse(decision.tunnelUp)
    }

    @Test
    fun tun2socksReadyConsentedNotHoldingStartsService() {
        val decision = readyDecision(
            consentGranted = true,
            serviceHoldingTun = false,
            tun2SocksRunning = true,
        )
        assertFalse(decision.requestConsent)
        assertTrue(decision.startService)
        assertFalse(decision.stopService)
        assertFalse(decision.startTun2Socks)
        assertTrue(decision.stopTun2Socks)
        assertFalse(decision.tunnelUp)
    }

    @Test
    fun tun2socksHoldingWithoutNativeStartsTun2Socks() {
        val decision = readyDecision(
            consentGranted = true,
            serviceHoldingTun = true,
            tun2SocksRunning = false,
        )
        assertFalse(decision.requestConsent)
        assertFalse(decision.startService)
        assertFalse(decision.stopService)
        assertTrue(decision.startTun2Socks)
        assertFalse(decision.stopTun2Socks)
        assertFalse(decision.tunnelUp)
    }

    @Test
    fun tun2socksAllTrueIsUp() {
        val decision = readyDecision(
            consentGranted = true,
            serviceHoldingTun = true,
            tun2SocksRunning = true,
        )
        assertFalse(decision.requestConsent)
        assertFalse(decision.startService)
        assertFalse(decision.stopService)
        assertFalse(decision.startTun2Socks)
        assertFalse(decision.stopTun2Socks)
        assertTrue(decision.tunnelUp)
    }

    @Test
    fun homeNodeStatusJsonMatchesContract() {
        val json = statusJson(
            TunnelStatusSnapshot(
                updatedEpochMs = 0,
                searchPath = "home_node",
                tunnelUp = false,
                tunIfname = "",
                tunAddr = "",
                tun2socksRunning = false,
                upstreamType = "socks5",
                upstreamReachable = false,
                lastOkEpochMs = 0,
                bindInterface = "",
                networkHandle = 0,
            ),
        )
        assertEquals(
            "{\"schema\":1,\"updated_epoch_ms\":0,\"search_path\":\"home_node\",\"tunnel_up\":false," +
                "\"tun_ifname\":\"\",\"tun_addr\":\"\",\"tun2socks_running\":false," +
                "\"tun2socks_thread\":\"tun2socks\",\"upstream\":{\"type\":\"socks5\",\"reachable\":false," +
                "\"last_ok_epoch_ms\":0},\"torrent_bind\":{\"interface\":\"\",\"network_handle\":0}}",
            json,
        )
        val obj = jsonObject(json)
        assertEquals(1, obj.getValue("schema").jsonPrimitive.int)
        assertEquals("tun2socks", obj.getValue("tun2socks_thread").jsonPrimitive.content)
        assertFalse(json.contains("\"password\""))
        assertFalse(json.contains("\"username\""))
        assertFalse(json.contains("\"user\""))
        assertFalse(json.contains("\"pass\""))
        assertFalse(json.contains("\"host\""))
    }

    @Test
    fun statusJsonTunnelUpNeedsIfname() {
        val snapshot = TunnelStatusSnapshot(
            updatedEpochMs = 0,
            searchPath = "tun2socks",
            tunnelUp = true,
            tunIfname = "",
            tunAddr = "",
            tun2socksRunning = true,
            upstreamType = "socks5",
            upstreamReachable = false,
            lastOkEpochMs = 0,
            bindInterface = "",
            networkHandle = 0,
        )
        val obj = jsonObject(statusJson(snapshot))
        assertFalse(obj.getValue("tunnel_up").jsonPrimitive.boolean)
        assertTrue(snapshot.tunnelUp)
    }

    @Test
    fun statusJsonUpSnapshotKeepsContractValues() {
        val json = statusJson(
            TunnelStatusSnapshot(
                updatedEpochMs = 8,
                searchPath = "tun2socks",
                tunnelUp = true,
                tunIfname = "tun0",
                tunAddr = "10.7.0.2",
                tun2socksRunning = true,
                upstreamType = "http",
                upstreamReachable = true,
                lastOkEpochMs = 100,
                bindInterface = "eth0",
                networkHandle = 42,
            ),
        )
        val obj = jsonObject(json)
        assertTrue(obj.getValue("tunnel_up").jsonPrimitive.boolean)
        assertEquals("tun0", obj.getValue("tun_ifname").jsonPrimitive.content)
        assertEquals("10.7.0.2", obj.getValue("tun_addr").jsonPrimitive.content)
        assertTrue(obj.getValue("tun2socks_running").jsonPrimitive.boolean)
        assertEquals("tun2socks", obj.getValue("tun2socks_thread").jsonPrimitive.content)
        val upstream = obj.getValue("upstream").jsonObject
        assertEquals("http", upstream.getValue("type").jsonPrimitive.content)
        assertTrue(upstream.getValue("reachable").jsonPrimitive.boolean)
        assertEquals(100L, upstream.getValue("last_ok_epoch_ms").jsonPrimitive.long)
        val bind = obj.getValue("torrent_bind").jsonObject
        assertEquals("eth0", bind.getValue("interface").jsonPrimitive.content)
        assertEquals(42L, bind.getValue("network_handle").jsonPrimitive.long)
    }

    @Test
    fun physicalBindStatusPrefersEthernetWhenTunnelUp() {
        val report = physicalBindStatus(sampleRows(), true)
        assertEquals("eth0", report.interfaceName)
        assertEquals(7L, report.networkHandle)
    }

    @Test
    fun physicalBindStatusBindsPhysicalWhenTunnelDown() {
        val report = physicalBindStatus(sampleRows(), false)
        assertEquals("eth0", report.interfaceName)
        assertEquals(7L, report.networkHandle)
    }

    @Test
    fun matchTunFindsAddress() {
        val tun = matchTun(
            listOf(
                "eth0" to "192.168.1.20",
                "tun0" to "10.7.0.2",
            ),
        )
        assertEquals("tun0", tun.name)
        assertEquals("10.7.0.2", tun.address)
    }

    @Test
    fun matchTunMissesWithoutAddress() {
        val tun = matchTun(listOf("eth0" to "192.168.1.20"))
        assertEquals("", tun.name)
        assertEquals("", tun.address)
    }

    private fun jsonObject(json: String) = Json.parseToJsonElement(json).jsonObject

    private fun readyDecision(
        consentGranted: Boolean,
        serviceHoldingTun: Boolean,
        tun2SocksRunning: Boolean,
    ): OrchestratorDecision {
        return orchestratorDecision(
            OrchestratorInput(
                path = PathKind.TUN2SOCKS,
                upstreamReady = true,
                consentGranted = consentGranted,
                serviceHoldingTun = serviceHoldingTun,
                tun2SocksRunning = tun2SocksRunning,
            ),
        )
    }

    private fun assertStopped(decision: OrchestratorDecision) {
        assertFalse(decision.requestConsent)
        assertFalse(decision.startService)
        assertTrue(decision.stopService)
        assertFalse(decision.startTun2Socks)
        assertTrue(decision.stopTun2Socks)
        assertFalse(decision.tunnelUp)
    }

    private fun sampleRows(): List<BindRow> {
        return listOf(
            BindRow(
                interfaceName = "eth0",
                vpnTransport = false,
                notVpn = true,
                internet = true,
                ethernet = true,
                wifi = false,
                networkHandle = 7,
            ),
            BindRow(
                interfaceName = "tun0",
                vpnTransport = true,
                notVpn = false,
                internet = true,
                ethernet = false,
                wifi = false,
                networkHandle = 9,
            ),
        )
    }
}
