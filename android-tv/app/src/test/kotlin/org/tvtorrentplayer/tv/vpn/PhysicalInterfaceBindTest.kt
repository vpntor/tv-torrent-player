package org.tvtorrentplayer.tv.vpn

import org.junit.Assert.assertEquals
import org.junit.Test

class PhysicalInterfaceBindTest {

    @Test
    fun flagFalseDirectModeStillBindsPhysicalEthernet() {
        val bind = PhysicalInterfaceResolver.bind(
            listOf(
                PhysicalCandidate("eth0", false, true, true, true, false),
                PhysicalCandidate("tun0", true, false, true, false, false),
            ),
            false,
        )
        assertEquals("eth0:6881", bind.listenInterfaces)
        assertEquals("eth0", bind.outgoingInterfaces)
        assertEquals(true, bind.bound)
    }

    @Test
    fun flagTrueVpnTun0StaysUnbound() {
        val bind = PhysicalInterfaceResolver.bind(
            listOf(PhysicalCandidate("tun0", true, false, true, false, false)),
            true,
        )
        assertEquals("0.0.0.0:6881", bind.listenInterfaces)
        assertEquals("", bind.outgoingInterfaces)
        assertEquals(false, bind.bound)
    }

    @Test
    fun flagTrueEthernetBesideVpnBindsEth0() {
        val bind = PhysicalInterfaceResolver.bind(
            listOf(
                PhysicalCandidate("eth0", false, true, true, true, false),
                PhysicalCandidate("tun0", true, false, true, false, false),
            ),
            true,
        )
        assertEquals("eth0:6881", bind.listenInterfaces)
        assertEquals("eth0", bind.outgoingInterfaces)
        assertEquals(true, bind.bound)
    }

    @Test
    fun flagTrueWifiOnlyBindsWlan0() {
        val bind = PhysicalInterfaceResolver.bind(
            listOf(PhysicalCandidate("wlan0", false, true, true, false, true)),
            true,
        )
        assertEquals("wlan0:6881", bind.listenInterfaces)
        assertEquals("wlan0", bind.outgoingInterfaces)
        assertEquals(true, bind.bound)
    }

    @Test
    fun flagTrueEthernetBeatsWifi() {
        val bind = PhysicalInterfaceResolver.bind(
            listOf(
                PhysicalCandidate("wlan0", false, true, true, false, true),
                PhysicalCandidate("eth0", false, true, true, true, false),
            ),
            true,
        )
        assertEquals("eth0:6881", bind.listenInterfaces)
        assertEquals("eth0", bind.outgoingInterfaces)
        assertEquals(true, bind.bound)
    }

    @Test
    fun flagTrueOtherPhysicalBindsRndis0() {
        val bind = PhysicalInterfaceResolver.bind(
            listOf(PhysicalCandidate("rndis0", false, true, true, false, false)),
            true,
        )
        assertEquals("rndis0:6881", bind.listenInterfaces)
        assertEquals("rndis0", bind.outgoingInterfaces)
        assertEquals(true, bind.bound)
    }

    @Test
    fun flagTrueUnusableNamesStayUnbound() {
        val bind = PhysicalInterfaceResolver.bind(
            listOf(
                PhysicalCandidate("lo", false, true, true, true, false),
                PhysicalCandidate("tun0", false, true, true, false, false),
                PhysicalCandidate("eth0:1", false, true, true, true, false),
                PhysicalCandidate("eth 0", false, true, true, true, false),
                PhysicalCandidate("", false, true, true, true, false),
            ),
            true,
        )
        assertEquals("0.0.0.0:6881", bind.listenInterfaces)
        assertEquals("", bind.outgoingInterfaces)
        assertEquals(false, bind.bound)
    }

    @Test
    fun flagTrueMissingNotVpnIsSkipped() {
        val bind = PhysicalInterfaceResolver.bind(
            listOf(PhysicalCandidate("eth0", false, false, true, true, false)),
            true,
        )
        assertEquals("0.0.0.0:6881", bind.listenInterfaces)
        assertEquals("", bind.outgoingInterfaces)
        assertEquals(false, bind.bound)
    }

    @Test
    fun flagTrueEthernetWithoutInternetStaysUnbound() {
        val bind = PhysicalInterfaceResolver.bind(
            listOf(PhysicalCandidate("eth0", false, true, false, true, false)),
            true,
        )
        assertEquals("0.0.0.0:6881", bind.listenInterfaces)
        assertEquals("", bind.outgoingInterfaces)
        assertEquals(false, bind.bound)
    }

    @Test
    fun flagTrueEqualEthernetRankUsesNameOrder() {
        val bind = PhysicalInterfaceResolver.bind(
            listOf(
                PhysicalCandidate("eth1", false, true, true, true, false),
                PhysicalCandidate("eth0", false, true, true, true, false),
            ),
            true,
        )
        assertEquals("eth0:6881", bind.listenInterfaces)
        assertEquals("eth0", bind.outgoingInterfaces)
        assertEquals(true, bind.bound)
    }
}
