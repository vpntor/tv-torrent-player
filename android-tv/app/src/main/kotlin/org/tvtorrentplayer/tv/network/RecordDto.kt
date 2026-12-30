package org.tvtorrentplayer.tv.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class NormalizedRecord(
    val url: String,
    @SerialName("prompt_version") val promptVersion: String? = null,
    @SerialName("clean_title") val cleanTitle: String? = null,
    val year: Int? = null,
    @SerialName("poster_url") val posterUrl: String? = null,
    @SerialName("video_codec") val videoCodec: String? = null,
    @SerialName("quality_tags") val qualityTags: List<String> = emptyList(),
    @SerialName("file_size_gb") val fileSizeGb: Double? = null,
    @SerialName("duration_minutes") val durationMinutes: Int? = null,
    @SerialName("audio_info") val audioInfo: String? = null,
    @SerialName("audio_tracks") val audioTracks: List<AudioTrackGroup> = emptyList(),
    @SerialName("subtitle_tracks") val subtitleTracks: List<SubtitleTrackEntry> = emptyList(),

    val subtitles: List<String> = emptyList(),
    val language: String? = null,
)

@Serializable
data class AudioTrackGroup(
    val language: String,
    val tracks: List<AudioTrackEntry> = emptyList(),
)

@Serializable
data class AudioTrackEntry(
    val index: Int = 0,
    val language: String = "",
    val type: String = "unknown",
    val studio: String? = null,
    val description: String? = null,
    val codec: String? = null,
    val channels: String? = null,
    @SerialName("bitrate_kbps") val bitrateKbps: Int? = null,
    val default: Boolean? = null,
)

@Serializable
data class SubtitleTrackEntry(
    val language: String,
    val format: String? = null,
    val type: String? = null,
    val delivery: String = "embedded",
    val title: String? = null,
)
