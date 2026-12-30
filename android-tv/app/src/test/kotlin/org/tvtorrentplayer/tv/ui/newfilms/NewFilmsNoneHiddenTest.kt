package org.tvtorrentplayer.tv.ui.newfilms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NewFilmsNoneHiddenTest {

    @Test
    fun negativeHiddenReturnsNull() {
        assertNull(NewFilmsNoneHidden.text(-1, 8, "none", "some"))
    }

    @Test
    fun zeroHiddenWithZeroCapReturnsNull() {
        assertNull(NewFilmsNoneHidden.text(0, 0, "none", "some"))
    }

    @Test
    fun zeroHiddenWithEightGbSaysNoneHidden() {
        assertEquals("none", NewFilmsNoneHidden.text(0, 8, "none", "some"))
    }

    @Test
    fun positiveHiddenSaysSomeHidden() {
        assertEquals("some", NewFilmsNoneHidden.text(3, 8, "none", "some"))
    }
}
