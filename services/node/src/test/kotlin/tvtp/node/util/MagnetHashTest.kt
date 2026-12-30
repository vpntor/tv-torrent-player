package tvtp.node.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MagnetHashTest {

    @Test
    fun blankMagnetReturnsNull() {
        assertNull(infoHashFromMagnet(null))
        assertNull(infoHashFromMagnet(""))
        assertNull(infoHashFromMagnet("   "))
    }

    @Test
    fun fortyHexBtihIsLowercased() {
        val magnet = "magnet:?xt=urn:btih:0123456789ABCDEFabcdef0123456789ABCDEFab&dn=sample"
        assertEquals(
            "0123456789abcdefabcdef0123456789abcdefab",
            infoHashFromMagnet(magnet),
        )
    }

    @Test
    fun topicUrlBuildsRutrackerViewTopic() {
        assertEquals(
            "https://rutracker.org/forum/viewtopic.php?t=123",
            topicUrl("123"),
        )
    }

    @Test
    fun topicIdFromUrlReadsThatTopic() {
        assertEquals("123", topicIdFromUrl(topicUrl("123")))
    }

    @Test
    fun urlWithoutTParameterReturnsNull() {
        assertNull(topicIdFromUrl("https://rutracker.org/forum/viewtopic.php"))
    }
}
