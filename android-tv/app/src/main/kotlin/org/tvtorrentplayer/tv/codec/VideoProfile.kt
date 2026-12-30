package org.tvtorrentplayer.tv.codec

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import org.tvtorrentplayer.tv.playback.tracks.PlaybackCodecRule
import org.tvtorrentplayer.tv.search.ReleaseMember

internal object VideoProfile {
    const val HIGH_10 = "H.264 High 10"
    private val high10 = Regex("""(?i)\b(?:hi10p?|high[ .-]?10p?)\b""")
    private val avc = Regex("""(?i)\b(?:[hx]\.?264|avc)\b""")
    private val tenBit = Regex("""(?i)\b10[ -]?bit\b""")
    private val otherVideo = Regex("""(?i)\b(?:hevc|[hx]\.?265|av1|vp\.?9)\b""")
    private val avc110 = Regex("""(?i)avc[13]\.(?:6e[0-9a-f]{4}|110\.\d+)""")

    fun namedHigh10(member: ReleaseMember): Boolean {
        val text = buildList {
            add(member.titleRaw)
            addAll(member.qualityTags)
            member.record?.let {
                it.videoCodec?.let(::add)
                addAll(it.qualityTags)
            }
        }.joinToString(" ")
        return !otherVideo.containsMatchIn(text) &&
            (high10.containsMatchIn(text) || (avc.containsMatchIn(text) && tenBit.containsMatchIn(text)))
    }

    fun isHigh10(mime: String?, codecs: String?): Boolean =
        mime == "video/avc" && codecs?.split(',')?.any { avc110.matches(it.trim()) } == true

    @androidx.annotation.OptIn(UnstableApi::class)
    fun rejectedFormat(mime: String?, codecs: String?, code: Int, support: Int): String? {
        if (mime == null || !mime.startsWith("video/")) return null
        when (code) {
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> Unit
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED -> if (support == C.FORMAT_HANDLED) return null
            else -> return null
        }
        return if (isHigh10(mime, codecs)) HIGH_10 else PlaybackCodecRule.displayName(mime)
    }

    fun cacheKey(member: ReleaseMember, fingerprint: String): String? {
        if (member.url.isBlank()) return null
        return "$fingerprint|${member.url}|${member.sizeBytes}"
    }
}
