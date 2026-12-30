package org.tvtorrentplayer.tv.auth

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.tvtorrentplayer.tv.rutracker.RuTrackerHttpFetch

class RuTrackerSignInClientTest {
    @Test
    fun cyrillicSubmissionUsesForumBytesWithoutLosingSpecialCharacters() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200).setBody(
                okio.Buffer().write("Неверный пароль".toByteArray(charset("windows-1251")))))
            val client = RuTrackerSignInClient(baseUrl = server.url("/forum/").toString())
            val result = client.submitLogin("Тест", "C+&%я", RuTrackerCaptcha("a+b", "cap_code_ab", ""), "ж")
            val form = server.takeRequest().body.readUtf8()
            assertEquals("login_username=%D2%E5%F1%F2&login_password=C%2B%26%25%FF&login=%C2%F5%EE%E4&cap_sid=a%2Bb&cap_code_ab=%E6", form)
            assertEquals("Неверный пароль", result.body)
        }
    }

    @Test
    fun unexpectedResponseIsNotWrongPassword() {
        val result = RuTrackerLoginParser.interpretLoginResponse("<input name=login_username>", false)
        assertEquals(RuTrackerLoginAttemptResult.Failure("login_form"), result)
    }

    @Test
    fun submitLogin_returnsSetCookieOnPost() {
        val server = MockWebServer()
        server.start()
        try {
            val client = RuTrackerSignInClient(baseUrl = server.url("/forum/").toString())
            server.enqueue(
                MockResponse()
                    .setResponseCode(302)
                    .addHeader("Set-Cookie", "bb_session=testvalue; Path=/forum/; Max-Age=1000")
                    .setBody("redirect"),
            )
            val fetch = client.submitLogin("user", "secret", null, null)
            val recorded = server.takeRequest()
            assertEquals("POST", recorded.method)
            assertEquals("/forum/login.php", recorded.path)
            assertNotNull(RuTrackerSessionStore.parseBbSession(fetch.setCookieHeaders))
            assertEquals("testvalue", RuTrackerSessionStore.parseBbSession(fetch.setCookieHeaders))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun fetchLoginPage_parsesCaptchaFromBody() {
        val server = MockWebServer()
        server.start()
        try {
            val html =
                """
                <form id="login-form">
                <input type="hidden" name="cap_sid" value="sid9">
                <input type="text" name="cap_code_zz">
                <img src="/captcha/x.png">
                </form>
                """.trimIndent()
            server.enqueue(MockResponse().setBody(html))
            val client = RuTrackerSignInClient(baseUrl = server.url("/forum/").toString())
            val fetch = client.fetchLoginPage()
            val page = RuTrackerLoginParser.parseLoginForm(fetch.body)
            assert(page is RuTrackerLoginPage.CaptchaPresent)
            val cap = (page as RuTrackerLoginPage.CaptchaPresent).captcha
            assertEquals("sid9", cap.sid)
            assertEquals("cap_code_zz", cap.codeField)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun redirectNeedsConfirmedAccountWithNoSecondPost() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(302)
                .addHeader("Set-Cookie", "bb_session=isolated; Path=/forum/; HttpOnly"))
            server.enqueue(MockResponse().setBody("<a id=logged-in-username>Viewer</a>"))
            val client = RuTrackerSignInClient(baseUrl = server.url("/forum/").toString())
            val reply = client.submitLogin("user", "test", null, null)
            assertEquals(RuTrackerLoginAttemptResult.Success("Viewer"),
                client.confirmLogin(reply, "cf_clearance=local", "test-agent"))
            assertEquals("POST", server.takeRequest().method)
            val read = server.takeRequest()
            assertEquals("GET", read.method)
            assertEquals("/forum/index.php", read.path)
            assertEquals("bb_session=isolated; cf_clearance=local", read.getHeader("Cookie"))
            assertEquals(0L, read.bodySize)
        }
    }

    @Test
    fun redirectWithPreviousCaptchaChecksAccountBeforeRequestingAnotherCode() {
        MockWebServer().use { server ->
            val client = RuTrackerSignInClient(baseUrl = server.url("/forum/").toString())
            val form = "<input name=cap_sid value=abc><input name=cap_code_123><img src='/captcha/demo.png'>"
            val redirect = RuTrackerHttpFetch(302, form, listOf("bb_session=isolated"))
            server.enqueue(MockResponse().setBody("<a id=logged-in-username>Viewer</a>"))
            assertEquals(RuTrackerLoginAttemptResult.Success("Viewer"), client.confirmLogin(redirect, "", ""))
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/forum/index.php", request.path)
            val retry = RuTrackerLoginAttemptResult.CaptchaRequired(requireNotNull(RuTrackerLoginParser.parseCaptcha(form)))
            server.enqueue(MockResponse().setBody("<input name=login_username>"))
            assertEquals(retry, client.confirmLogin(redirect, "", ""))
            assertEquals(retry, client.confirmLogin(redirect.copy(statusCode = 200), "", ""))
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun guestCookieOrChallengeCannotBeAcceptedAsLogin() {
        MockWebServer().use { server ->
            val client = RuTrackerSignInClient(baseUrl = server.url("/forum/").toString())
            val redirect = RuTrackerHttpFetch(302, "", listOf("bb_session=guest"))
            server.enqueue(MockResponse().setBody("<input name=login_username>"))
            assertEquals(RuTrackerLoginAttemptResult.Failure("unconfirmed"), client.confirmLogin(redirect, "", ""))
            server.enqueue(MockResponse().setResponseCode(403).setBody("<title>Just a moment...</title>"))
            assertEquals(RuTrackerLoginAttemptResult.Failure("cloudflare"), client.confirmLogin(redirect, "", ""))
            val wrong = redirect.copy(statusCode = 200, body = "Вы ввели неверное имя пользователя или пароль")
            assertEquals(RuTrackerLoginAttemptResult.WrongCredentials(null), client.confirmLogin(wrong, "", ""))
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun doNotCollectSecretsForAProxyPageOrAnIncompleteCaptcha() {
        assertEquals(RuTrackerLoginPage.Unavailable, RuTrackerLoginParser.parseLoginForm("<h1>Not available</h1>"))
        assertEquals(RuTrackerLoginPage.Unavailable,
            RuTrackerLoginParser.parseLoginForm("<input name=login_username><input name=cap_sid value=abc>"))
        assertEquals(RuTrackerLoginPage.Ready, RuTrackerLoginParser.parseLoginForm("<input name=login_username>"))
    }
}
