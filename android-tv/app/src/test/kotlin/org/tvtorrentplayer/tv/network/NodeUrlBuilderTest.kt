package org.tvtorrentplayer.tv.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NodeUrlBuilderTest {
    @Test
    fun normalizesEditedAddressAndPreservesCustomPortAndScheme() {
        assertEquals("192.0.2.12", NodeUrlBuilder.parse(" 192.0.2.12:8765 ")?.stored())
        assertEquals("http://192.0.2.12:8765", NodeUrlBuilder.buildBaseUrl("192.0.2.12"))
        assertEquals("node.local:8799", NodeUrlBuilder.parse("http://node.local:8799/health")?.stored())
        assertEquals("https://node.local:443", NodeUrlBuilder.parse("HTTPS://node.local:443/")?.stored())
        assertEquals("http://[2001:db8::1]:8765", NodeUrlBuilder.buildBaseUrl("[2001:db8::1]"))
    }

    @Test
    fun rejectsLabelCredentialsAndMalformedPorts() {
        for (address in listOf("", "Home node address", "node:", "node:-1", "node:0", "node:99999",
                "node:abc", "me@node", "https://node?q=1", "file:///node")) {
            assertNull(address, NodeUrlBuilder.buildBaseUrl(address))
        }
    }
}
