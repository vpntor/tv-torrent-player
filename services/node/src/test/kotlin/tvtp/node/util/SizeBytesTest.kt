package tvtp.node.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SizeBytesTest {

    @Test
    fun nullAndBlankReturnNull() {
        assertNull(parseSizeBytes(null))
        assertNull(parseSizeBytes(""))
        assertNull(parseSizeBytes("   "))
    }

    @Test
    fun gigabytesUseBinaryUnits() {
        assertEquals((2.75 * 1024 * 1024 * 1024).toLong(), parseSizeBytes("2.75 GB"))
    }

    @Test
    fun megabytesUse1024Squared() {
        assertEquals((512.0 * 1024 * 1024).toLong(), parseSizeBytes("512 MB"))
    }

    @Test
    fun bytesAreTheAmount() {
        assertEquals(100L, parseSizeBytes("100 B"))
    }

    @Test
    fun missingSizeReturnsNull() {
        assertNull(parseSizeBytes("no size"))
    }
}
