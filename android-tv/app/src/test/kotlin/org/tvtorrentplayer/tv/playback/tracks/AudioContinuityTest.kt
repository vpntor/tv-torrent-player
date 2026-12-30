package org.tvtorrentplayer.tv.playback.tracks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioContinuityTest {
    private val ua = ContainerAudioDescriptor("a:2:0", "ukr", "Studio", 6, false, 1, 2, 0, "audio/aac")
    private val ru = ua.copy(languageTag = "ru", label = "Russian", isContainerDefault = true)

    @Test
    fun followsLanguageWhenMedia3ReusesOldGroupForRussian() {
        val moved = ua.copy(stableId = "a:3:0", languageTag = "uk", groupIndex = 3)
        assertEquals(moved, AudioContinuity.match(ua, listOf(ru, moved)))
        assertNull(AudioContinuity.match(ua, listOf(ru)))
    }

    @Test
    fun prefersSameStudioAndAvoidsCommentary() {
        val other = ua.copy(label = "Other")
        val moved = ua.copy(stableId = "a:6:0", groupIndex = 6)
        assertEquals(moved, AudioContinuity.match(ua, listOf(other, moved)))
        assertNull(AudioContinuity.match(ua, listOf(other.copy(label = "Director commentary"))))
    }
}
