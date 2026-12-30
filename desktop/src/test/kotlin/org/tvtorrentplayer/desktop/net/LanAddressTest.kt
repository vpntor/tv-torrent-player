package org.tvtorrentplayer.desktop.net

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class LanAddressTest {
    @Test
    fun prefersAHomeLanAddress() {
        assertEquals(
            "192.168.42.90",
            LanAddress.choose(listOf("127.0.0.1", "169.254.1.1", "10.0.0.5", "192.168.42.90")),
        )
    }

    @Test
    fun usesTenWhenThereIsNoHomeLan() {
        assertEquals("10.1.2.3", LanAddress.choose(listOf("10.1.2.3", "172.16.0.9")))
    }

    @Test
    fun skipsLoopbackLinkLocalAndIpv6() {
        assertNull(LanAddress.choose(listOf("127.0.0.1", "169.254.8.8", "fe80::1", "")))
    }

    @Test
    fun buildsTheUrlTheTvShouldUse() {
        assertEquals(
            "http://192.168.42.90:8765",
            LanAddress.tvUrl(listOf("192.168.42.90"), 8765),
        )
        assertNull(LanAddress.tvUrl(emptyList(), 8765))
    }

    @Test
    fun excludesDocumentationRanges() {
        assertNull(LanAddress.choose(listOf("192.0.2.10", "198.51.100.20", "203.0.113.5")))
    }
}
