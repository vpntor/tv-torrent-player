package tvtp.node.download

import tvtp.node.util.ApiException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class DownloadRequestTest {
    private val hash = "0123456789abcdef0123456789abcdef01234567"

    @Test
    fun acceptsCamelCaseEpisodeBody() {
        val command = parseDownloadCommand(
            DownloadRequestBody(
                magnet = "magnet:?xt=urn:btih:$hash&dn=Example",
                infoHash = hash.uppercase(),
                title = " Show ",
                scope = "episode",
                season = 1,
                fileIndexes = listOf(2, 2, 5),
            ),
        )
        assertEquals(hash, command.infoHash)
        assertEquals("Show", command.title)
        assertEquals(DownloadScope.EPISODE, command.scope)
        assertEquals(1, command.season)
        assertEquals(setOf(2, 5), command.fileIndexes)
    }

    @Test
    fun allScopeDoesNotRequireIndexes() {
        val command = parseDownloadCommand(
            DownloadRequestBody(
                magnet = "magnet:?xt=urn:btih:$hash",
                title = "Pack",
                scope = "all",
            ),
        )
        assertEquals(DownloadScope.ALL, command.scope)
        assertEquals(emptySet(), command.fileIndexes)
        assertEquals(hash, command.infoHash)
    }

    @Test
    fun seasonRequiresSeasonAndIndexes() {
        val missingSeason = assertFailsWith<ApiException> {
            parseDownloadCommand(
                DownloadRequestBody(
                    magnet = "magnet:?xt=urn:btih:$hash",
                    title = "Season",
                    scope = "season",
                    file_indexes = listOf(0),
                ),
            )
        }
        assertEquals(400, missingSeason.httpStatus)
        assertEquals("BAD_REQUEST", missingSeason.code)

        val missingIndexes = assertFailsWith<ApiException> {
            parseDownloadCommand(
                DownloadRequestBody(
                    magnet = "magnet:?xt=urn:btih:$hash",
                    title = "Episode",
                    scope = "episode",
                ),
            )
        }
        assertEquals("fileIndexes is required when scope is season or episode", missingIndexes.message)
    }

    @Test
    fun rejectsHashThatDoesNotMatchMagnet() {
        val error = assertFailsWith<ApiException> {
            parseDownloadCommand(
                DownloadRequestBody(
                    magnet = "magnet:?xt=urn:btih:$hash",
                    info_hash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                    title = "Nope",
                    scope = "all",
                ),
            )
        }
        assertEquals("info_hash does not match magnet", error.message)
        assertFalseMessageHasSecret(error.message)
    }

    @Test
    fun parsesDeleteIndexes() {
        assertNull(parseRemoveIndexes(null))
        assertNull(parseRemoveIndexes("  "))
        assertEquals(setOf(1, 2), parseRemoveIndexes("1, 2"))
        val bad = assertFailsWith<ApiException> { parseRemoveIndexes("1,x") }
        assertEquals(400, bad.httpStatus)
    }

    private fun assertFalseMessageHasSecret(message: String) {
        val lower = message.lowercase()
        for (secret in listOf("password", "cookie", "api_key", "gemini", "magnet:")) {
            kotlin.test.assertFalse(lower.contains(secret), secret)
        }
    }
}
