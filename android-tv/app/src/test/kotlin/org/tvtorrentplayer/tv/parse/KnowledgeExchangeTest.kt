package org.tvtorrentplayer.tv.parse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KnowledgeExchangeTest {

    @Test
    fun mergePointerHashes_dropsJunkAndDuplicates() {
        val local = "ab".repeat(20)
        val first = "cd".repeat(20)
        val merged = KnowledgeExchange.mergePointerHashes(
            "  ${local.uppercase()} ",
            listOf(first.uppercase(), "zz", "  $first ", local, "", "gg", "x".repeat(41)),
        )
        assertEquals(listOf(local, first), merged)
    }

    @Test
    fun mergePointerHashes_keepsLocalHashWhenTheListIsFull() {
        val local = hash(0)
        val remotes = (1..40).map { hash(it) } + listOf("  ${local.uppercase()}  ", "zz", hash(2))
        val merged = KnowledgeExchange.mergePointerHashes("\n${local.uppercase()} ", remotes)
        assertEquals(32, merged.size)
        assertEquals(KnowledgeExchange.MAX_POINTER_HASHES, merged.size)
        assertEquals(local, merged.first())
        assertEquals((1..31).map { hash(it) }, merged.drop(1))
        assertFalse(merged.contains(hash(32)))
        assertEquals(merged.toSet().size, merged.size)
        assertEquals(merged, KnowledgeExchange.unpackInfoHashes(KnowledgeExchange.packInfoHashes(merged)))
    }

    @Test
    fun unchangedSnapshot_keepsThePreviousInfoHash() {
        val snapshot = """{"format":1,"submissions":[]}"""
        val infoHash = "ab".repeat(20)
        val same = KnowledgeExchange.snapshotPublishDecision(snapshot, snapshot, "  ${infoHash.uppercase()} ")
        assertFalse(same.republish)
        assertEquals(infoHash, same.infoHash)

        val changed = KnowledgeExchange.snapshotPublishDecision(snapshot, "$snapshot ", infoHash)
        assertTrue(changed.republish)
        assertNull(changed.infoHash)

        val firstPublish = KnowledgeExchange.snapshotPublishDecision(null, snapshot, infoHash)
        assertTrue(firstPublish.republish)
        assertNull(firstPublish.infoHash)

        val missingHash = KnowledgeExchange.snapshotPublishDecision(snapshot, snapshot, "nope")
        assertTrue(missingHash.republish)
        assertNull(missingHash.infoHash)
    }

    @Test
    fun pausedThenEnabled_callsResume() {
        val started = true
        var paused = false
        assertEquals(
            KnowledgeExchange.KnowledgeSessionAction.PAUSE,
            KnowledgeExchange.knowledgeSessionAction(started, paused, sharing = false),
        )
        paused = true
        assertEquals(
            KnowledgeExchange.KnowledgeSessionAction.IDLE,
            KnowledgeExchange.knowledgeSessionAction(started, paused, sharing = false),
        )
        assertEquals(
            KnowledgeExchange.KnowledgeSessionAction.IDLE,
            KnowledgeExchange.knowledgeSessionAction(started = false, paused = false, sharing = false),
        )
        assertEquals(
            KnowledgeExchange.KnowledgeSessionAction.RESUME,
            KnowledgeExchange.knowledgeSessionAction(started, paused, sharing = true),
        )
        assertEquals(
            KnowledgeExchange.KnowledgeSessionAction.IDLE,
            KnowledgeExchange.knowledgeSessionAction(started, paused = false, sharing = true),
        )
        assertEquals(
            KnowledgeExchange.KnowledgeSessionAction.START,
            KnowledgeExchange.knowledgeSessionAction(started = false, paused = false, sharing = true),
        )
    }

    private fun hash(n: Int): String = n.toString(16).padStart(40, '0')
}
