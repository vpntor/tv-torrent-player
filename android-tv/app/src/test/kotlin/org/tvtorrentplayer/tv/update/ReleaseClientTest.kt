package org.tvtorrentplayer.tv.update

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import okio.ByteString.Companion.toByteString
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit

class ReleaseClientTest {
    @get:Rule val temp = TemporaryFolder()
    private val repo = "example/player"
    private val path = "/$repo/releases"
    private val bytes = ByteArray(185_613) { (it % 253).toByte() }
    private val release = sampleRelease.copy(sizeBytes = bytes.size.toLong(), sha256 = bytes.toByteString().sha256().hex())

    private fun client(server: MockWebServer): ReleaseClient {
        val base = server.url("/")
        val builder = OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url
            val target = base.newBuilder().encodedPath(url.encodedPath).encodedQuery(url.encodedQuery).build()
            chain.proceed(chain.request().newBuilder().url(target).build())
        }
        return ReleaseClient(repo, builder)
    }

    private fun ReleaseClient.latest() = latest(release.applicationId, 165, 30)
    private fun ReleaseClient.getApk(
        info: ReleaseInfo = release,
        space: Long = Long.MAX_VALUE,
        inspect: (File) -> Unit = {},
        progress: (Int) -> Unit = {},
    ) = download(info, temp.root, { space }, inspect, progress)

    private fun redirect(url: String) = MockResponse().setResponseCode(302).addHeader("Location", url)

    @Test fun pinnedTagDoesNotChangeWhenLatestMoves() {
        MockWebServer().use { server ->
            val client = client(server)
            server.enqueue(redirect("https://github.com$path/download/v166/update.json"))
            server.enqueue(redirect("https://release-assets.githubusercontent.com/release/metadata?token=ephemeral"))
            server.enqueue(MockResponse().setBody(Json.encodeToString(release)))
            val first = client.latest()!!
            server.enqueue(MockResponse().setBody(Json.encodeToString(release.copy(tag = "v167", versionCode = 167))))
            assertEquals(167, client.latest()?.versionCode)
            server.enqueue(redirect("https://objects.githubusercontent.com/release/apk"))
            server.enqueue(MockResponse().setChunkedBody(Buffer().write(bytes), 11991))
            val progress = mutableListOf<Int>()
            val file = client.getApk(first, inspect = { assertArrayEquals(bytes, it.readBytes()) }, progress = { progress.add(it) })
            assertEquals(100, progress.last())
            assertEquals(progress.distinct().sorted(), progress)
            assertArrayEquals(bytes, file.readBytes())
            assertEquals(listOf("verified.apk"), temp.root.list()!!.toList())
            val requests = List(6) { server.takeRequest() }
            assertEquals("$path/latest/download/update.json", requests[0].path)
            assertEquals("$path/download/v166/tv-torrent-player.apk", requests[4].path)
            requests.forEach {
                assertNull(it.getHeader("Cookie"))
                assertNull(it.getHeader("Authorization"))
                assertEquals("identity", it.getHeader("Accept-Encoding"))
            }
        }
    }

    @Test fun credentialsUntrustedHostsWrongTagsAndDowngradesNeverReceiveRequests() {
        MockWebServer().use { server ->
            val client = client(server)
            val rejected = listOf(
                "http://github.com$path/download/v166/update.json", "https://bad.invalid/path",
                "https://release-assets.githubusercontent.com.bad.invalid/a", "https://objects.githubusercontent.com:8080/blob",
                "https://user:password@objects.githubusercontent.com/blob", "https://github.com/another/repo/releases/download/v166/update.json",
                "https://github.com$path/download/v166-beta/update.json", "file:///tmp/a", "https://github.com$path/download/v166/install.apk",
            )
            for (target in rejected) {
                server.enqueue(redirect(target))
                assertThrows(UpdateException::class.java) { client.latest() }
            }
            server.enqueue(redirect("https://github.com$path/download/v167/tv-torrent-player.apk"))
            assertThrows(UpdateException::class.java) { client.getApk() }
            assertEquals(rejected.size + 1, server.requestCount)
            assertTrue(temp.root.list()!!.isEmpty())
        }
    }

    @Test fun metadataCannotSwitchVersionsAfterTaggedRedirect() {
        MockWebServer().use { server ->
            val client = client(server)
            server.enqueue(redirect("https://github.com$path/download/v167/update.json"))
            server.enqueue(redirect("https://release-assets.githubusercontent.com/blob"))
            server.enqueue(MockResponse().setBody(Json.encodeToString(release)))
            assertThrows(UpdateException::class.java) { client.latest() }
            server.enqueue(redirect("https://github.com$path/download/v166/update.json"))
            server.enqueue(redirect("https://github.com$path/download/v167/update.json"))
            assertThrows(UpdateException::class.java) { client.latest() }
            assertEquals(5, server.requestCount)
        }
    }

    @Test fun redirectLoopAndOversizedJsonAreBounded() {
        MockWebServer().use { server ->
            val client = client(server)
            repeat(6) { server.enqueue(redirect("https://objects.githubusercontent.com/cycle")) }
            assertThrows(UpdateException::class.java) { client.latest() }
            assertEquals(6, server.requestCount)
            server.enqueue(MockResponse().setChunkedBody(" ".repeat(MAX_METADATA_BYTES + 1), 400))
            assertThrows(UpdateException::class.java) { client.latest() }
            server.enqueue(MockResponse().setBody(" ".repeat(MAX_METADATA_BYTES + 1)))
            assertThrows(UpdateException::class.java) { client.latest() }
        }
    }

    @Test fun missingAssetsAndOfflineTimeoutLeaveNoFiles() {
        MockWebServer().use { server ->
            val client = client(server)
            repeat(2) { server.enqueue(MockResponse().setResponseCode(404)) }
            assertEquals(UpdateError.UNAVAILABLE, assertThrows(UpdateException::class.java) { client.latest() }.problem)
            assertEquals(UpdateError.UNAVAILABLE, assertThrows(UpdateException::class.java) { client.getApk() }.problem)
            server.enqueue(MockResponse().setResponseCode(503))
            assertThrows(IOException::class.java) { client.latest() }
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
            assertThrows(IOException::class.java) { client.getApk() }
            val timedOut = ReleaseClient(repo, OkHttpClient.Builder().addInterceptor { throw SocketTimeoutException() })
            assertThrows(SocketTimeoutException::class.java) { timedOut.getApk() }
            assertTrue(temp.root.list()!!.isEmpty())
        }
    }

    @Test fun rejectLengthBeforeCopyAndVerifyChunkedLengthAndDigest() {
        MockWebServer().use { server ->
            val client = client(server)
            server.enqueue(MockResponse().setBody("short"))
            assertThrows(UpdateException::class.java) { client.getApk() }
            for (bad in listOf(bytes.copyOf(bytes.size - 1), bytes.copyOf(bytes.size + 1), bytes.reversedArray())) {
                server.enqueue(MockResponse().setChunkedBody(Buffer().write(bad), 4096))
                assertThrows(UpdateException::class.java) { client.getApk(inspect = { fail("unverified bytes") }) }
                assertTrue(temp.root.list()!!.isEmpty())
            }
        }
    }

    @Test fun noDownloadWithoutSpaceAndNoPartialAfterCancellationOrRejection() {
        MockWebServer().use { server ->
            val client = client(server)
            assertEquals(UpdateError.SPACE, assertThrows(UpdateException::class.java) {
                client.getApk(space = 1L)
            }.problem)
            assertEquals(0, server.requestCount)
            repeat(2) { server.enqueue(MockResponse().setBody(Buffer().write(bytes))) }
            assertThrows(CancellationException::class.java) {
                client.getApk(progress = { if (it > 20) throw CancellationException() })
            }
            assertTrue(temp.root.list()!!.isEmpty())
            assertThrows(UpdateException::class.java) {
                client.getApk(inspect = { throw UpdateException(UpdateError.INVALID) })
            }
            assertTrue(temp.root.list()!!.isEmpty())
        }
    }

    @Test fun cancelClosesABlockedRequest() {
        MockWebServer().use { server ->
            val client = client(server)
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            val job = java.util.concurrent.CompletableFuture.supplyAsync { runCatching { client.getApk() }.isFailure }
            assertNotNull(server.takeRequest(2, TimeUnit.SECONDS))
            client.cancel()
            assertTrue(job.get(3, TimeUnit.SECONDS))
            assertTrue(temp.root.list()!!.isEmpty())
        }
    }
}
