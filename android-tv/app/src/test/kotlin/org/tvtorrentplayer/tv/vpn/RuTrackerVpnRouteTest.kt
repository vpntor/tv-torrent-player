package org.tvtorrentplayer.tv.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tvtorrentplayer.tv.data.AppSettings

class RuTrackerVpnRouteTest {

    @Test
    fun twoPublicAddressesBecomePrefix32SortedAndDeduped() {
        val routes = RuTrackerRouteBuilder.routesFor(listOf("2.2.2.2", "10.0.0.1", "2.2.2.2"))
        assertEquals(2, routes.size)
        assertEquals("10.0.0.1", routes[0].address)
        assertEquals(32, routes[0].prefixLength)
        assertEquals("2.2.2.2", routes[1].address)
        assertEquals(32, routes[1].prefixLength)
    }

    @Test
    fun repeatedAddressIsOneRoute() {
        val routes = RuTrackerRouteBuilder.routesFor(listOf("8.8.8.8", "8.8.8.8"))
        assertEquals(1, routes.size)
        assertEquals("8.8.8.8", routes[0].address)
        assertEquals(32, routes[0].prefixLength)
    }

    @Test
    fun invalidQuadsProduceAnEmptyList() {
        assertTrue(RuTrackerRouteBuilder.routesFor(listOf("0.0.0.0")).isEmpty())
        assertTrue(RuTrackerRouteBuilder.routesFor(listOf("256.1.1.1")).isEmpty())
        assertTrue(RuTrackerRouteBuilder.routesFor(listOf("01.2.3.4")).isEmpty())
        assertTrue(RuTrackerRouteBuilder.routesFor(listOf("1.2.3")).isEmpty())
        assertTrue(RuTrackerRouteBuilder.routesFor(listOf("1.2.3.4.5")).isEmpty())
    }

    @Test
    fun ipv6ProducesAnEmptyList() {
        assertTrue(RuTrackerRouteBuilder.routesFor(listOf("2001:db8::1")).isEmpty())
    }

    @Test
    fun hostnameProducesAnEmptyList() {
        assertTrue(RuTrackerRouteBuilder.routesFor(listOf("rutracker.org")).isEmpty())
    }

    @Test
    fun emptyInputProducesAnEmptyList() {
        assertTrue(RuTrackerRouteBuilder.routesFor(emptyList()).isEmpty())
    }

    @Test
    fun sameDestinationsIgnoresOrderAndNonIpv4() {
        assertTrue(
            RuTrackerRouteBuilder.sameDestinations(
                listOf("2.2.2.2", "10.0.0.1"),
                listOf("10.0.0.1", "2.2.2.2"),
            ),
        )
        assertTrue(
            RuTrackerRouteBuilder.sameDestinations(
                listOf("10.0.0.1"),
                listOf("10.0.0.1", "2001:db8::1", "rutracker.org", "0.0.0.0"),
            ),
        )
        assertFalse(
            RuTrackerRouteBuilder.sameDestinations(
                listOf("10.0.0.1"),
                listOf("10.0.0.1", "2.2.2.2"),
            ),
        )
        assertFalse(
            RuTrackerRouteBuilder.sameDestinations(
                listOf("10.0.0.1", "2.2.2.2"),
                listOf("10.0.0.1"),
            ),
        )
    }

    @Test
    fun homeNodeIsTheDefaultAndConsentAppliesOnlyForTun2Socks() {
        assertEquals(RuTrackerPath.HOME_NODE, AppSettings().ruTrackerPath)
        assertFalse(consentApplies(RuTrackerPath.HOME_NODE))
        assertTrue(consentApplies(RuTrackerPath.TUN2SOCKS))
    }

    @Test
    fun upstreamToStringOmitsPassword() {
        val endpoint = UpstreamEndpoint(
            type = UpstreamType.SOCKS5,
            host = "192.0.2.1",
            port = 1080,
            username = "user-sample",
            password = "pw-sample",
        )
        val text = endpoint.toString()
        assertFalse(text.contains("pw-sample"))
        assertFalse(text.contains("user-sample"))
        assertTrue(text.contains("192.0.2.1"))
        assertTrue(text.contains("1080"))
    }

    @Test
    fun searchUrlUsesTrackerPhpAndSortedForums() {
        val url = RuTrackerSearchProbe.searchUrl("test film")
        assertTrue(url.contains("tracker.php"))
        assertTrue(url.contains("nm=test+film"))
        assertTrue(url.contains("f=4,7,9,22,33,46,93,119,124,189,352,718,911,921,2100,2198,2366"))
        assertFalse(url.contains("756"))
        assertFalse(url.contains("214"))
        assertFalse(url.contains("917"))
        assertFalse(url.contains(" "))
    }
}
