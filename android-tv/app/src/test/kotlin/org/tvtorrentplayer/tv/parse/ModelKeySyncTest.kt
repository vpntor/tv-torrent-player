package org.tvtorrentplayer.tv.parse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelKeySyncTest {

    @Test
    fun emptyTelevisionTakesTheHomeKey() {
        assertEquals("from-home", ModelKeySync.incoming("", "from-home"))
    }

    @Test
    fun savedTelevisionKeyStays() {
        assertNull(ModelKeySync.incoming("already", "from-home"))
    }

    @Test
    fun blankHomeFileChangesNothing() {
        assertNull(ModelKeySync.incoming("", "  "))
        assertNull(ModelKeySync.incoming("already", null))
    }
}
