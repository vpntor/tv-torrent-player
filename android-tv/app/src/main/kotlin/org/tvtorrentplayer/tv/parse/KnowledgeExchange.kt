package org.tvtorrentplayer.tv.parse

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.security.MessageDigest

@Serializable
data class KnowledgeSubmission(
    val url: String,
    val promptVersion: String,
    val pageHash: String,
    val canonicalJson: String,
    val contributorId: String,
)

@Serializable
data class KnowledgeSnapshot(
    val format: Int = 1,
    val submissions: List<KnowledgeSubmission> = emptyList(),
)

object KnowledgeExchange {
    const val FORMAT = 1
    const val ACCEPT_VOTES = 3
    const val MAX_SUBMISSIONS = 400
    const val MAX_POINTER_HASHES = 32
    const val DHT_SALT = "tvtp-parse-knowledge-v1"
    const val TRACKER = "udp://tracker.opentrackr.org:1337/announce"

    private val infoHashPattern = Regex("[0-9a-f]{40}")

    enum class KnowledgeSessionAction {
        START,
        RESUME,
        PAUSE,
        IDLE,
    }

    data class SnapshotPublish(
        val republish: Boolean,
        val infoHash: String?,
    )

    const val DISCOVERY_PUBLIC_HEX =
        "7d5f71a840fcf1caf99f9c0c2b1488fcf770b99c1748b22c3e18fbab93b00967"
    const val DISCOVERY_SECRET_HEX =
        "bc31c50d497fb5114134d98d405ea8d24e5baa584c846f9458ca0d571332868b7d5f71a840fcf1caf99f9c0c2b1488fcf770b99c1748b22c3e18fbab93b00967"

    private val json = Json { encodeDefaults = true }

    fun pageHash(firstPost: String): String {
        val norm = firstPost.replace(Regex("\\s+"), " ").trim()
        val digest = MessageDigest.getInstance("SHA-256").digest(norm.toByteArray(Charsets.UTF_8))
        return "sha256:" + digest.joinToString("") { "%02x".format(it) }
    }

    fun canonicalJson(raw: String): String {
        val element = Json.parseToJsonElement(raw)
        return json.encodeToString(JsonElement.serializer(), sort(element))
    }

    fun accepted(submissions: List<KnowledgeSubmission>, threshold: Int = ACCEPT_VOTES): List<KnowledgeSubmission> {
        return submissions
            .groupBy { Triple(it.url, it.pageHash, it.canonicalJson) }
            .values
            .filter { group -> group.map { it.contributorId }.distinct().size >= threshold }
            .map { it.first() }
    }

    fun packSnapshot(submissions: List<KnowledgeSubmission>): String {
        val capped = submissions.take(MAX_SUBMISSIONS)
        return json.encodeToString(KnowledgeSnapshot.serializer(), KnowledgeSnapshot(FORMAT, capped))
    }

    fun unpackSnapshot(raw: String): List<KnowledgeSubmission> {
        val snap = json.decodeFromString(KnowledgeSnapshot.serializer(), raw)
        if (snap.format != FORMAT) return emptyList()
        return snap.submissions.filter {
            it.url.startsWith("http") && it.pageHash.isNotBlank() && it.canonicalJson.startsWith("{")
        }
    }

    fun packInfoHashes(hashes: List<String>): String =
        hashes.mapNotNull { canonicalInfoHash(it) }.distinct().take(MAX_POINTER_HASHES).joinToString(",")

    fun unpackInfoHashes(raw: String): List<String> =
        raw.split(',').mapNotNull { canonicalInfoHash(it) }

    fun mergePointerHashes(localHash: String, remoteHashes: List<String>): List<String> {
        val local = canonicalInfoHash(localHash)
        val merged = ArrayList<String>(MAX_POINTER_HASHES)
        if (local != null) merged.add(local)
        for (raw in remoteHashes) {
            if (merged.size >= MAX_POINTER_HASHES) break
            val hash = canonicalInfoHash(raw) ?: continue
            if (hash in merged) continue
            merged.add(hash)
        }
        return merged
    }

    fun snapshotPublishDecision(
        previousSnapshot: String?,
        nextSnapshot: String,
        previousInfoHash: String?,
    ): SnapshotPublish {
        val sameBytes = previousSnapshot != null &&
            previousSnapshot.toByteArray(Charsets.UTF_8).contentEquals(nextSnapshot.toByteArray(Charsets.UTF_8))
        val kept = canonicalInfoHash(previousInfoHash.orEmpty())
        if (sameBytes && kept != null) return SnapshotPublish(republish = false, infoHash = kept)
        return SnapshotPublish(republish = true, infoHash = null)
    }

    fun knowledgeSessionAction(started: Boolean, paused: Boolean, sharing: Boolean): KnowledgeSessionAction {
        if (!sharing) {
            return if (started && !paused) KnowledgeSessionAction.PAUSE else KnowledgeSessionAction.IDLE
        }
        if (!started) return KnowledgeSessionAction.START
        if (paused) return KnowledgeSessionAction.RESUME
        return KnowledgeSessionAction.IDLE
    }

    private fun canonicalInfoHash(raw: String): String? {
        val clean = raw.trim().lowercase()
        return clean.takeIf { infoHashPattern.matches(it) }
    }

    fun magnet(infoHash: String): String =
        "magnet:?xt=urn:btih:${infoHash.lowercase()}&dn=tvtp-parse-knowledge&tr=udp%3A%2F%2Ftracker.opentrackr.org%3A1337%2Fannounce"

    fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim()
        require(clean.length % 2 == 0)
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private fun sort(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> JsonObject(element.entries.sortedBy { it.key }.associate { it.key to sort(it.value) })
        is JsonArray -> JsonArray(element.map { sort(it) })
        is JsonPrimitive -> element
        else -> element
    }
}
