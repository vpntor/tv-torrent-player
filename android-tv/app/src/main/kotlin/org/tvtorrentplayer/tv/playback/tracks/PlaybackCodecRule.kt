package org.tvtorrentplayer.tv.playback.tracks

object PlaybackCodecRule {

    sealed class Verdict {
        data object Incomplete : Verdict()

        data class Play(
            val playableVideoMimes: List<String>,
            val playableAudioMimes: List<String>,
        ) : Verdict()

        data class Blocked(val missingCodecNames: List<String>) : Verdict()
    }

    val softwareDtsMimes: Set<String> = setOf(
        "audio/vnd.dts",
        "audio/vnd.dts.express",
    )

    fun withSoftwareDecoders(advertisedHardware: Set<String>): Set<String> =
        advertisedHardware + softwareDtsMimes

    fun decide(
        videoMimes: List<String?>,
        audioMimes: List<String?>,
        advertisedDecoders: Set<String>,
    ): Verdict {
        if (videoMimes.isEmpty() && audioMimes.isEmpty()) return Verdict.Incomplete

        val videoKnown = videoMimes.mapNotNull { normalizeMime(it) }
        val audioKnown = audioMimes.mapNotNull { normalizeMime(it) }
        if (videoMimes.isNotEmpty() && videoKnown.isEmpty()) return Verdict.Incomplete
        if (audioMimes.isNotEmpty() && audioKnown.isEmpty()) return Verdict.Incomplete
        if (waitingForMime(videoMimes, videoKnown, advertisedDecoders)) return Verdict.Incomplete
        if (waitingForMime(audioMimes, audioKnown, advertisedDecoders)) return Verdict.Incomplete

        val playableVideo = videoKnown.filter { isDecodable(it, advertisedDecoders) }.distinct()
        val playableAudio = audioKnown.filter { isDecodable(it, advertisedDecoders) }.distinct()
        val videoBlocked = videoMimes.isNotEmpty() && playableVideo.isEmpty()
        val audioBlocked = audioMimes.isNotEmpty() && playableAudio.isEmpty()
        if (videoBlocked || audioBlocked) {
            val names = buildList {
                if (videoBlocked) addAll(missingNames(videoKnown, advertisedDecoders))
                if (audioBlocked) addAll(missingNames(audioKnown, advertisedDecoders))
            }.distinct()
            return Verdict.Blocked(names)
        }
        return Verdict.Play(playableVideo, playableAudio)
    }

    fun isDecodable(mime: String?, advertisedDecoders: Set<String>): Boolean {
        val target = normalizeMime(mime) ?: return false
        val advertised = advertisedDecoders.mapNotNull { normalizeMime(it) }
        if (advertised.any { it == target }) return true
        val family = familyOf(target) ?: return false
        return advertised.any { familyOf(it) == family }
    }

    fun displayName(mime: String?): String {
        val normalized = normalizeMime(mime) ?: return "unknown"
        return when (familyOf(normalized)) {
            "h264" -> "H.264"
            "hevc" -> "HEVC"
            "av1" -> "AV1"
            "vp9" -> "VP9"
            "dolby-vision" -> "Dolby Vision"
            "mpeg4" -> "MPEG-4"
            "dtshd" -> "DTS-HD"
            "dtsx" -> "DTS:X"
            "dts" -> "DTS"
            "truehd" -> "TrueHD"
            "eac3" -> "E-AC-3"
            "ac3" -> "AC-3"
            "aac" -> "AAC"
            "vorbis" -> "Vorbis"
            "opus" -> "Opus"
            "flac" -> "FLAC"
            "mp3" -> "MP3"
            else -> normalized
        }
    }

    private fun waitingForMime(
        slots: List<String?>,
        known: List<String>,
        advertisedDecoders: Set<String>,
    ): Boolean =
        slots.isNotEmpty() &&
            known.size < slots.size &&
            known.none { isDecodable(it, advertisedDecoders) }

    private fun missingNames(known: List<String>, advertisedDecoders: Set<String>): List<String> =
        known.filter { !isDecodable(it, advertisedDecoders) }.map { displayName(it) }

    fun normalizeMime(mime: String?): String? {
        val raw = mime?.trim()?.lowercase() ?: return null

        if (raw.contains("dts") && raw.contains("profile=lbr")) {
            return "audio/vnd.dts.express"
        }
        val stripped = raw.substringBefore(';').trim()
        return stripped.takeIf { it.isNotEmpty() }
    }

    private fun familyOf(mime: String): String? {
        val m = mime.lowercase()
        if (m.startsWith("video/") || m.startsWith("video")) {
            return when {
                m.contains("dolby") || m.contains("dvhe") || m.contains("dvh1") || m.contains("dav1") ->
                    "dolby-vision"
                m.contains("av01") || m.contains("/av1") || m.endsWith("av1") -> "av1"
                m.contains("hevc") || m.contains("h265") || m.contains("h.265") -> "hevc"
                m.contains("vp9") || m.contains("vp09") -> "vp9"
                m.contains("avc") || m.contains("h264") || m.contains("h.264") -> "h264"
                m.contains("mp4v") || m.contains("mpeg4") -> "mpeg4"
                else -> null
            }
        }
        return when {

            m.contains("dts") && (m.contains("uhd") || m.contains("dtsx")) -> "dtsx"
            m.contains("dts") && (m.contains("hd") || m.contains(".ma") || m.contains("hra")) -> "dtshd"
            m.contains("dts") -> "dts"
            m.contains("truehd") || m.contains("mlp") -> "truehd"
            m.contains("eac3") || m.contains("e-ac-3") || m.contains("ec-3") -> "eac3"
            m.contains("ac-3") || m.contains("ac3") -> "ac3"
            m.contains("mp4a") || m.contains("aac") -> "aac"
            m.contains("vorbis") -> "vorbis"
            m.contains("opus") -> "opus"
            m.contains("flac") -> "flac"
            m.contains("mpeg") || m.contains("mp3") -> "mp3"
            else -> null
        }
    }
}
