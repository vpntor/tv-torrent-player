package org.tvtorrentplayer.tv.rutracker

import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import okhttp3.OkHttpClient

class OfficialRuTrackerProxyTest {

    @Test
    fun allowlistMatchesExtensionDomains() {
        assertTrue(OfficialRuTrackerProxy.shouldProxyHost("rutracker.org"))
        assertTrue(OfficialRuTrackerProxy.shouldProxyHost("www.rutracker.org"))
        assertTrue(OfficialRuTrackerProxy.shouldProxyHost("api.rutracker.cc"))
        assertTrue(OfficialRuTrackerProxy.shouldProxyHost("static.rutracker.cc"))
        assertFalse(OfficialRuTrackerProxy.shouldProxyHost("example.com"))
        assertFalse(OfficialRuTrackerProxy.shouldProxyHost("google.com"))
    }

    @Test
    fun maybeWrapLeavesClientWhenDisabledOrVpn() {
        val base = OkHttpClient()
        assertSame(base, OfficialRuTrackerProxy.maybeWrapClient(base, officialProxyEnabled = false, systemVpnActive = false))
        assertSame(base, OfficialRuTrackerProxy.maybeWrapClient(base, officialProxyEnabled = true, systemVpnActive = true))
    }

    @Test
    fun maybeWrapBuildsDistinctClientWhenEnabled() {
        val base = OkHttpClient()
        val wrapped = OfficialRuTrackerProxy.maybeWrapClient(base, officialProxyEnabled = true, systemVpnActive = false)
        assertTrue(wrapped !== base)
    }

    @Test
    fun proxyEndpointPinned() {
        assertTrue(OfficialRuTrackerProxy.HOST == "ps1.blockme.site")
        assertTrue(OfficialRuTrackerProxy.PORT == 443)
    }

    @Test
    fun wrappedClientSocketFactoryCreateSocketDoesNotThrow() {
        val base = OkHttpClient()
        val wrapped = OfficialRuTrackerProxy.maybeWrapClient(base, officialProxyEnabled = true, systemVpnActive = false)
        wrapped.socketFactory.createSocket()
    }
}
