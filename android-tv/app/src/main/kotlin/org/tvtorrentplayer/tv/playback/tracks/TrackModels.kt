package org.tvtorrentplayer.tv.playback.tracks

import org.tvtorrentplayer.tv.network.AudioTrackEntry
import org.tvtorrentplayer.tv.network.NormalizedRecord
import org.tvtorrentplayer.tv.network.SubtitleTrackEntry

data class ContainerAudioDescriptor(
    val stableId: String,
    val languageTag: String?,
    val label: String?,
    val channelCount: Int,
    val isContainerDefault: Boolean,
    val globalOrderIndex: Int,
    val groupIndex: Int,
    val trackIndexInGroup: Int,
    val codecMime: String?,
)

data class ContainerTextDescriptor(
    val stableId: String,
    val languageTag: String?,
    val label: String?,
    val globalOrderIndex: Int,
    val groupIndex: Int,
    val trackIndexInGroup: Int,
    val isForced: Boolean,
    val isSdh: Boolean,
)

data class UserTrackOverride(
    val audioStableId: String,
    val textStableId: String?,
    val subtitlesOff: Boolean,
)

enum class FallbackKind {

    ORIGINAL_WITH_SUBS,

    CONTAINER_DEFAULT,
}

data class FallbackNoticeSpec(
    val kind: FallbackKind,
    val audioLanguage: String?,
    val audioTypeLabel: String?,
    val subtitleLanguage: String?,
)

data class TrackSelectionOutcome(
    val audioStableId: String?,
    val textStableId: String?,
    val subtitlesEnabled: Boolean,
    val fallbackNotice: FallbackNoticeSpec?,
)

data class MappedMetadataAudio(
    val entry: AudioTrackEntry,
    val groupLanguage: String,
    val globalIndex: Int,
)

fun flattenMetadataAudio(record: NormalizedRecord?): List<MappedMetadataAudio> {
    if (record == null) return emptyList()
    var order = 0
    val out = mutableListOf<MappedMetadataAudio>()
    for (group in record.audioTracks) {
        for (track in group.tracks) {
            order++
            out += MappedMetadataAudio(track, group.language, order)
        }
    }
    return out
}

fun metadataSubtitleTracks(record: NormalizedRecord?): List<SubtitleTrackEntry> {
    val tracks = record?.subtitleTracks.orEmpty()
    if (tracks.isNotEmpty()) return tracks
    return record?.subtitles.orEmpty().map { lang ->
        SubtitleTrackEntry(
            language = lang,
            format = null,
            type = "full",
            delivery = "embedded",
        )
    }
}

fun codecPreferScore(codecOrMime: String?): Int {
    val s = codecOrMime?.lowercase().orEmpty()
    return when {
        s.contains("aac") || s.contains("mp4a") -> 0
        s.contains("ac-3") || s.contains("ac3") || s.contains("ec-3") || s.contains("eac3") -> 1
        s.contains("dts") || s.contains("truehd") || s.contains("mlp") -> 5
        s.isBlank() -> 3
        else -> 3
    }
}

fun isCommentaryLabel(label: String?): Boolean {
    if (label.isNullOrBlank()) return false
    val text = label.lowercase()
    return text.contains("commentary") ||
        text.contains("comments") ||
        text.contains("comment") ||
        text.contains("комментар")
}

fun parseChannelCount(channels: String?): Int {
    if (channels.isNullOrBlank()) return 0
    val m = Regex("""(\d+)""").find(channels)
    return m?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
}

object TrackStableIds {
    const val SUBS_OFF = "subs:off"

    fun audio(groupIndex: Int, trackIndex: Int): String = "a:$groupIndex:$trackIndex"

    fun text(groupIndex: Int, trackIndex: Int): String = "t:$groupIndex:$trackIndex"
}
