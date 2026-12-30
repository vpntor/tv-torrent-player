package org.tvtorrentplayer.tv.playback.tracks

internal object AudioTrackLabel {
    fun language(track: ContainerAudioDescriptor): String? =
        Iso639.toIso6391(track.languageTag) ?: Iso639.fromLabel(track.label)

    fun format(track: ContainerAudioDescriptor, type: String?, studio: String?, codec: String?): String {
        val parts = listOfNotNull(track.label, type, studio, codec)
            .map { it.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }
        return (listOf("#${track.globalOrderIndex + 1}") + parts).joinToString(" · ")
    }
}
