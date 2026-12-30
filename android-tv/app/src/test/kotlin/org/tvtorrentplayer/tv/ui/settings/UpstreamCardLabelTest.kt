package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class UpstreamCardLabelTest {

    @Test
    fun blankDetailStaysTheTitle() {
        assertEquals("Upstream proxy", UpstreamCardLabel.line("Upstream proxy", ""))
    }

    @Test
    fun whitespaceDetailStaysTheTitle() {
        assertEquals("Upstream proxy", UpstreamCardLabel.line("Upstream proxy", "   "))
    }

    @Test
    fun savedUpstreamReadsUpstreamProxyDotSocks() {
        assertEquals(
            "Upstream proxy · socks5 192.0.2.10:46831",
            UpstreamCardLabel.line("Upstream proxy", "socks5 192.0.2.10:46831"),
        )
    }
}
