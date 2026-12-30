package org.tvtorrentplayer.tv.playback.tracks

object AudioContinuity {
    fun match(previous: ContainerAudioDescriptor, available: List<ContainerAudioDescriptor>): ContainerAudioDescriptor? {
        val language = languageOf(previous)
        val candidates = available.filter {
            languageOf(it) == language && isCommentaryLabel(it.label) == isCommentaryLabel(previous.label) &&
                (language != null || it.label == previous.label)
        }
        return candidates.maxByOrNull {
            (if (it.label == previous.label) 16 else 0) +
                (if (it.codecMime == previous.codecMime) 8 else 0) +
                (if (it.channelCount == previous.channelCount) 4 else 0) +
                (if (it.stableId == previous.stableId) 2 else 0) +
                (if (it.globalOrderIndex == previous.globalOrderIndex) 1 else 0)
        }
    }

    private fun languageOf(track: ContainerAudioDescriptor) =
        Iso639.toIso6391(track.languageTag) ?: Iso639.fromLabel(track.label)
}
