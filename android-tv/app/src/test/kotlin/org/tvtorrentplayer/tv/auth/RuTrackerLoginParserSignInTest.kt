package org.tvtorrentplayer.tv.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RuTrackerLoginParserSignInTest {

    @Test
    fun wrongPasswordDetected() {
        val result =
            RuTrackerLoginParser.interpretLoginResponse(
                "<p>Неверный пароль</p>",
                hasSession = false,
            )
        assertTrue(result is RuTrackerLoginAttemptResult.WrongCredentials)
    }

    @Test
    fun successWhenSessionPresent() {
        val result =
            RuTrackerLoginParser.interpretLoginResponse(
                "<a id=\"logged-in-username\">bob</a>",
                hasSession = true,
            )
        assertTrue(result is RuTrackerLoginAttemptResult.Success)
        assertEquals("bob", (result as RuTrackerLoginAttemptResult.Success).username)
    }
}
