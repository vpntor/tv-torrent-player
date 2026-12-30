package org.tvtorrentplayer.tv.playback.tracks

import android.content.Context
import android.util.Pair
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import org.tvtorrentplayer.tv.codec.VideoProfile

@OptIn(UnstableApi::class)
internal class VideoTrackSelector(context: Context) : DefaultTrackSelector(context) {
    override fun selectVideoTrack(
        mappedTrackInfo: MappedTrackInfo,
        rendererFormatSupports: Array<Array<IntArray>>,
        rendererMixedMimeTypeAdaptationSupports: IntArray,
        params: Parameters,
    ): Pair<ExoTrackSelection.Definition, Int>? {
        val selected = super.selectVideoTrack(
            mappedTrackInfo, rendererFormatSupports, rendererMixedMimeTypeAdaptationSupports, params,
        ) ?: return null
        val definition = selected.first
        val renderer = selected.second
        val group = mappedTrackInfo.getTrackGroups(renderer).indexOf(definition.group)
        if (group >= 0 && definition.tracks.all { track ->
                val format = definition.group.getFormat(track)
                mappedTrackInfo.getTrackSupport(renderer, group, track) != C.FORMAT_HANDLED &&
                    VideoProfile.isHigh10(format.sampleMimeType, format.codecs)
            }
        ) return null
        return selected
    }
}
