package org.tvtorrentplayer.desktop.node

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class LogViewTest {

    @Test
    fun ordinaryLinesStay() {
        val lines = LogView.visible(
            listOf(
                "node listening on 9000",
                "keyboard layout unchanged",
            ),
        )
        assertEquals(listOf("node listening on 9000", "keyboard layout unchanged"), lines)
    }

    @Test
    fun cookiesClearanceAndKeysAreDropped() {
        val cookie = "cookie-must-not-appear"
        val clearance = "clearance-must-not-appear"
        val key = "key-must-not-appear"
        val lines = LogView.visible(
            listOf(
                "node listening on 9000",
                "Set-Cookie: $cookie",
                "cf_clearance=$clearance",
                "api_key=$key",
                "Authorization: Bearer $key",
            ),
        )
        assertEquals(listOf("node listening on 9000"), lines)
        val shown = lines.joinToString("\n")
        assertFalse(shown.contains(cookie))
        assertFalse(shown.contains(clearance))
        assertFalse(shown.contains(key))
    }
}
