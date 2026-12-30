package org.tvtorrentplayer.tv.auth

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.net.URI
import java.util.Base64
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class PhoneSignInServerTest {
    private val client = OkHttpClient.Builder().callTimeout(3, TimeUnit.SECONDS).build()
    private val address = InetAddress.getByName("127.0.0.1")
    private val queue = LinkedBlockingQueue<PhoneInput>()
    private fun server(timeout: Long = 5000L) = PhoneSignInServer(
        "<script src='@script'></script>".toByteArray(), "/*keyboard*/".toByteArray(), timeout,
    ) { queue.add(it) }

    private fun encoded(url: URI): ByteArray {
        val key = Base64.getUrlDecoder().decode(url.fragment)
        val iv = ByteArray(12) { (it + 1).toByte() }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        val sample = """{"username":"Тест","password":"Тихо+&","captcha":"abc"}"""
        return iv + cipher.doFinal(sample.toByteArray())
    }

    private fun post(url: URI, body: ByteArray, origin: String = "http://${url.authority}"): Int {
        val request = Request.Builder().url(url.toString()).header("Origin", origin)
            .post(body.toRequestBody("application/octet-stream".toMediaType())).build()
        return client.newCall(request).execute().use { it.code }
    }

    @Test
    fun servesOnlyThisScreenAndAcceptsOneEncryptedPost() {
        server().use { service ->
            val url = URI(service.open(address))
            val request = Request.Builder().url(url.toString()).get().build()
            client.newCall(request).execute().use { r ->
                assertEquals(200, r.code)
                assertEquals("no-store", r.header("Cache-Control"))
                assertEquals("DENY", r.header("X-Frame-Options"))
                val page = r.body!!.string()
                assertFalse(page.contains(url.fragment))
                assertTrue(page.contains(url.path + ".js"))
            }
            client.newCall(request.newBuilder().url("http://${url.authority}/").build()).execute().use {
                assertEquals(403, it.code)
            }
            val body = encoded(url)
            assertEquals(403, post(url, body, "https://example.org"))
            assertEquals(400, post(url, ByteArray(28)))
            assertEquals(400, post(url, ByteArray(4100)))
            assertEquals(400, post(url, body.copyOf().also { it[12] = (it[12].toInt() xor 1).toByte() }))
            assertTrue(queue.isEmpty())
            assertEquals(202, post(url, body))
            val input = queue.poll(1, TimeUnit.SECONDS)
            assertEquals("Тест", input.username)
            assertEquals("Тихо+&", input.password)
            assertEquals("abc", input.captcha)
            assertFalse(input.toString().contains(input.password))
            assertNotEquals(202, runCatching { post(url, body) }.getOrNull())
            assertTrue(queue.isEmpty())
        }
    }

    @Test
    fun renewingQrInvalidatesThePreviousFormAndKey() {
        val first = server().use { URI(it.open(address)) }
        val previous = encoded(first)
        server().use { service ->
            val second = URI(service.open(address))
            assertNotEquals(first.fragment, second.fragment)
            assertNotEquals(first.path, second.path)
            assertNotEquals(202, runCatching { post(first, previous) }.getOrNull())
            assertEquals(400, post(second, previous))
            assertTrue(queue.isEmpty())
        }
    }

    @Test
    fun pastDeadlineMakesTheKeyboardUnavailable() {
        server(0).use { service ->
            val url = URI(service.open(address))
            assertNotEquals(202, runCatching { post(url, encoded(url)) }.getOrNull())
            assertTrue(queue.isEmpty())
        }
    }
}
