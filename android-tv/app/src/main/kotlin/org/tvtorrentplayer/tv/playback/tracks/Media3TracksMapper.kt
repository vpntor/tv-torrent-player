package org.tvtorrentplayer.tv.playback.tracks

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector

@UnstableApi
object Media3TracksMapper {

    fun extractVideoMimes(tracks: Tracks): List<String?> {
        val out = mutableListOf<String?>()
        for (groupIndex in 0 until tracks.groups.size) {
            val group = tracks.groups[groupIndex]
            if (group.type != C.TRACK_TYPE_VIDEO) continue
            for (t in 0 until group.length) {
                out += group.getTrackFormat(t).sampleMimeType
            }
        }
        return out
    }

    fun extractContainerAudio(tracks: Tracks): List<ContainerAudioDescriptor> {
        val out = mutableListOf<ContainerAudioDescriptor>()
        var global = 0
        for (groupIndex in 0 until tracks.groups.size) {
            val group = tracks.groups[groupIndex]
            if (group.type != C.TRACK_TYPE_AUDIO) continue
            for (t in 0 until group.length) {
                val format = group.getTrackFormat(t)
                out += ContainerAudioDescriptor(
                    stableId = TrackStableIds.audio(groupIndex, t),
                    languageTag = format.language,
                    label = format.label,
                    channelCount = format.channelCount,
                    isContainerDefault = (format.selectionFlags and C.SELECTION_FLAG_DEFAULT) != 0,
                    globalOrderIndex = global++,
                    groupIndex = groupIndex,
                    trackIndexInGroup = t,
                    codecMime = format.sampleMimeType,
                )
            }
        }
        return out
    }

    fun selectedAudioStableId(tracks: Tracks): String? {
        for (groupIndex in 0 until tracks.groups.size) {
            val group = tracks.groups[groupIndex]
            if (group.type != C.TRACK_TYPE_AUDIO) continue
            for (t in 0 until group.length) {
                if (group.isTrackSelected(t)) return TrackStableIds.audio(groupIndex, t)
            }
        }
        return null
    }

    fun extractContainerText(tracks: Tracks): List<ContainerTextDescriptor> {
        val out = mutableListOf<ContainerTextDescriptor>()
        var global = 0
        for (groupIndex in 0 until tracks.groups.size) {
            val group = tracks.groups[groupIndex]
            if (group.type != C.TRACK_TYPE_TEXT) continue
            for (t in 0 until group.length) {
                val format = group.getTrackFormat(t)
                val roleFlags = format.roleFlags
                out += ContainerTextDescriptor(
                    stableId = TrackStableIds.text(groupIndex, t),
                    languageTag = format.language,
                    label = format.label,
                    globalOrderIndex = global++,
                    groupIndex = groupIndex,
                    trackIndexInGroup = t,
                    isForced = (roleFlags and (C.ROLE_FLAG_SUPPLEMENTARY or C.ROLE_FLAG_ENHANCED_DIALOG_INTELLIGIBILITY)) != 0 ||
                        format.label?.contains("forced", ignoreCase = true) == true,
                    isSdh = (roleFlags and C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND) != 0 ||
                        format.label?.contains("sdh", ignoreCase = true) == true,
                )
            }
        }
        return out
    }

    fun applyAudioSelection(
        selector: DefaultTrackSelector,
        tracks: Tracks,
        audioStableId: String?,
    ) {
        if (audioStableId == null) return
        val parts = audioStableId.removePrefix("a:").split(":")
        if (parts.size != 2) return
        val g = parts[0].toIntOrNull() ?: return
        val t = parts[1].toIntOrNull() ?: return
        if (g >= tracks.groups.size) return
        val group = tracks.groups[g]
        if (t >= group.length) return
        val override = androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, listOf(t))
        val params = selector.parameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .addOverride(override)
            .build()
        selector.parameters = params
    }

    fun applyTextSelection(
        selector: DefaultTrackSelector,
        tracks: Tracks,
        textStableId: String?,
        enabled: Boolean,
    ) {
        val builder = selector.parameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !enabled)
        builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
        if (enabled && textStableId != null && textStableId != TrackStableIds.SUBS_OFF) {
            val parts = textStableId.removePrefix("t:").split(":")
            if (parts.size == 2) {
                val g = parts[0].toIntOrNull()
                val t = parts[1].toIntOrNull()
                if (g != null && t != null && g < tracks.groups.size) {
                    val group = tracks.groups[g]
                    if (t < group.length) {
                        val override = androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, listOf(t))
                        builder.addOverride(override)
                    }
                }
            }
        }
        selector.parameters = builder.build()
    }

    fun findAudioGroup(tracks: Tracks, stableId: String): Pair<TrackGroup, Int>? {
        val parts = stableId.removePrefix("a:").split(":")
        if (parts.size != 2) return null
        val g = parts[0].toIntOrNull() ?: return null
        val t = parts[1].toIntOrNull() ?: return null
        if (g >= tracks.groups.size) return null
        val group = tracks.groups[g]
        if (t >= group.length) return null
        return group.mediaTrackGroup to t
    }
}
