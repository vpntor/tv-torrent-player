package org.tvtorrentplayer.tv.cloudflare

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CfClearanceStoreTest {

    @Test
    fun parseCfClearance_fromJar() {
        val token = CfClearanceStore.parseCfClearance("a=1; cf_clearance=abc; other=2")
        assertEquals("abc", token)
    }

    @Test
    fun parseCfClearance_missing() {
        assertNull(CfClearanceStore.parseCfClearance("a=1"))
    }
}
