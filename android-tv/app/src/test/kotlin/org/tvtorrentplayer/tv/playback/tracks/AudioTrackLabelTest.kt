package org.tvtorrentplayer.tv.playback.tracks

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioTrackLabelTest {
    private val track = ContainerAudioDescriptor("a:2:0", "rus", "MVO", 6, false, 1, 2, 0, "audio/ac3")

    @Test fun distinguishesTwoVoicesEvenWhenTheLanguageAndCodecAreIdentical() {
        assertEquals("ru", AudioTrackLabel.language(track))
        assertEquals("#2 · MVO · AC3", AudioTrackLabel.format(track, "mvo", null, "AC3"))
        val other = track.copy(label = "DVO", globalOrderIndex = 0)
        assertEquals("#1 · DVO · Studio · AC3", AudioTrackLabel.format(other, null, "Studio", "AC3"))
    }

    @Test fun fallsBackToSpokenLanguageInTheNameOrAnOrdinalInsteadOfASelectorId() {
        assertEquals("ru", AudioTrackLabel.language(track.copy(languageTag = "und", label = "RUS / MVO")))
        assertEquals("#2", AudioTrackLabel.format(track.copy(label = null), null, null, null))
    }
}
