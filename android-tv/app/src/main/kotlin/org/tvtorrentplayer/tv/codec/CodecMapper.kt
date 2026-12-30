package org.tvtorrentplayer.tv.codec

enum class CodecFamily {
    H264,
    HEVC,
    AV1,
    VP9,
    DOLBY_VISION,
    UNKNOWN,
}

object CodecMapper {
    fun resolveFamily(
        videoCodec: String?,
        qualityTags: List<String>,
        titleRaw: String,
    ): CodecFamily? {
        val haystack = buildList {
            videoCodec?.let { add(it) }
            addAll(qualityTags)
            add(titleRaw)
        }.joinToString(" ").lowercase()

        return when {
            haystack.contains("dolby vision") || haystack.contains(" dv ") || haystack.contains("dv hevc") ->
                CodecFamily.DOLBY_VISION
            haystack.contains("av1") -> CodecFamily.AV1
            haystack.contains("hevc") || haystack.contains("h265") || haystack.contains("x265") ->
                CodecFamily.HEVC
            haystack.contains("vp9") -> CodecFamily.VP9
            haystack.contains("h264") || haystack.contains("h.264") || haystack.contains("x264") ||
                haystack.contains("avc") -> CodecFamily.H264
            videoCodec.isNullOrBlank() -> null
            else -> CodecFamily.UNKNOWN
        }
    }
}
