package org.tvtorrentplayer.tv.playback.tracks

import org.tvtorrentplayer.tv.search.ReleaseMember

object ReleaseListCodecSplit {

    data class Groups(
        val playable: List<ReleaseMember>,
        val unsupported: List<ReleaseMember>,
    )

    fun split(
        members: List<ReleaseMember>,
        advertisedDecoders: Set<String>,
        unsupportedVideo: (ReleaseMember) -> String? = { null },
    ): Groups {
        val playable = ArrayList<ReleaseMember>(members.size)
        val unsupported = ArrayList<ReleaseMember>()
        for (member in members) {
            if (unsupportedVideo(member) != null || isUnsupported(member, advertisedDecoders)) unsupported.add(member)
            else playable.add(member)
        }
        return Groups(playable, unsupported)
    }

    fun isUnsupported(member: ReleaseMember, advertisedDecoders: Set<String>): Boolean {
        val named = namedMimes(member)
        if (named.video.isEmpty() && named.audio.isEmpty()) return false
        return PlaybackCodecRule.decide(
            videoMimes = named.video,
            audioMimes = named.audio,
            advertisedDecoders = advertisedDecoders,
        ) is PlaybackCodecRule.Verdict.Blocked
    }

    fun missingDisplayNames(member: ReleaseMember, advertisedDecoders: Set<String>): List<String> {
        if (!isUnsupported(member, advertisedDecoders)) return emptyList()
        val named = namedMimes(member)
        val verdict = PlaybackCodecRule.decide(
            videoMimes = named.video,
            audioMimes = named.audio,
            advertisedDecoders = advertisedDecoders,
        )
        val blocked = verdict as? PlaybackCodecRule.Verdict.Blocked ?: return emptyList()
        return blocked.missingCodecNames
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { label ->
                val shown = PlaybackCodecRule.displayName(label)
                if (shown.equals(label, ignoreCase = true)) label else shown
            }
            .filter { it.isNotBlank() }
            .distinct()
    }

    private data class Named(val video: List<String>, val audio: List<String>)

    private enum class Kind { VIDEO, AUDIO }

    private data class Token(val regex: Regex, val mime: String, val kind: Kind)

    private data class Hit(val start: Int, val end: Int, val mime: String, val kind: Kind)

    private val tokens = listOf(
        Token(Regex("""(?i)dolby\s*vision"""), "video/dolby-vision", Kind.VIDEO),
        Token(Regex("""(?i)\bx\.?265\b|\bh\.?265\b|\bhevc\b"""), "video/hevc", Kind.VIDEO),
        Token(Regex("""(?i)\bav1\b"""), "video/av01", Kind.VIDEO),
        Token(Regex("""(?i)\bvp\.?9\b"""), "video/x-vnd.on2.vp9", Kind.VIDEO),
        Token(Regex("""(?i)\bx\.?264\b|\bh\.?264\b|\bavc\b"""), "video/avc", Kind.VIDEO),
        Token(Regex("""(?i)\bdts[\s.\-]*hd(?:[\s.\-]*ma)?\b|\bdtshd\b"""), "audio/vnd.dts.hd", Kind.AUDIO),
        Token(Regex("""(?i)\btrue[\s.\-]*hd\b"""), "audio/truehd", Kind.AUDIO),
        Token(
            Regex("""(?i)dolby\s*digital\s*plus|\be[\s.\-]*ac[\s.\-]*3\b|\beac3\b|\bddp\b"""),
            "audio/eac3",
            Kind.AUDIO,
        ),
        Token(Regex("""(?i)dolby\s*digital|\bac[\s.\-]*3\b"""), "audio/ac3", Kind.AUDIO),
        Token(Regex("""(?i)\bdts\b"""), "audio/vnd.dts", Kind.AUDIO),
        Token(Regex("""(?i)\baac\b"""), "audio/mp4a-latm", Kind.AUDIO),
        Token(Regex("""(?i)\bflac\b"""), "audio/flac", Kind.AUDIO),
        Token(Regex("""(?i)\bopus\b"""), "audio/opus", Kind.AUDIO),
        Token(Regex("""(?i)\bvorbis\b"""), "audio/vorbis", Kind.AUDIO),
        Token(Regex("""(?i)\bmp3\b"""), "audio/mpeg", Kind.AUDIO),
    )

    private fun namedMimes(member: ReleaseMember): Named {
        val text = haystack(member)
        val hits = mutableListOf<Hit>()
        for (token in tokens) {
            for (match in token.regex.findAll(text)) {
                hits.add(Hit(match.range.first, match.range.last + 1, token.mime, token.kind))
            }
        }
        hits.sortWith(compareBy<Hit> { it.start }.thenByDescending { it.end - it.start })
        val kept = mutableListOf<Hit>()
        for (hit in hits) {
            if (kept.any { it.start < hit.end && hit.start < it.end }) continue
            kept.add(hit)
        }
        return Named(
            video = kept.filter { it.kind == Kind.VIDEO }.map { it.mime }.distinct(),
            audio = kept.filter { it.kind == Kind.AUDIO }.map { it.mime }.distinct(),
        )
    }

    private fun haystack(member: ReleaseMember): String {
        val record = member.record
        val parts = ArrayList<String>()
        parts.add(member.titleRaw)
        parts.addAll(member.qualityTags)
        if (record != null) {
            record.videoCodec?.let { parts.add(it) }
            record.audioInfo?.let { parts.add(it) }
            parts.addAll(record.qualityTags)
            for (group in record.audioTracks) {
                for (track in group.tracks) {
                    track.codec?.let { parts.add(it) }
                    track.description?.let { parts.add(it) }
                    if (track.type.isNotBlank()) parts.add(track.type)
                }
            }
        }
        return parts.joinToString(" ")
    }
}
