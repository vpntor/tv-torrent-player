package org.tvtorrentplayer.tv.ui.details

object ReleaseTitleFacts {

    data class Parsed(
        val quality: String,
        val video: String,
        val audio: String,
    )

    private enum class Kind { QUALITY, VIDEO, AUDIO }

    private data class Spec(val regex: Regex, val label: String, val kind: Kind)

    private data class Hit(val start: Int, val end: Int, val label: String, val kind: Kind)

    private val specs = listOf(
        Spec(Regex("""(?i)\bdts[\s.\-]*hd[\s.\-]*ma\b"""), "DTS-HD MA", Kind.AUDIO),
        Spec(Regex("""(?i)\bdts[\s.\-]*hd\b|\bdtshd\b"""), "DTS-HD", Kind.AUDIO),
        Spec(Regex("""(?i)\btrue[\s.\-]*hd\b"""), "TrueHD", Kind.AUDIO),
        Spec(Regex("""(?i)\bdolby\s*digital\s*plus\b|\be[\s.\-]*ac[\s.\-]*3\b|\beac3\b"""), "E-AC-3", Kind.AUDIO),
        Spec(Regex("""(?i)\bdolby\s*digital\b|\bac[\s.\-]*3\b"""), "AC-3", Kind.AUDIO),
        Spec(Regex("""(?i)\bdts\b"""), "DTS", Kind.AUDIO),
        Spec(Regex("""(?i)\baac\b"""), "AAC", Kind.AUDIO),
        Spec(Regex("""(?i)\bflac\b"""), "FLAC", Kind.AUDIO),
        Spec(Regex("""(?i)\bmp3\b"""), "MP3", Kind.AUDIO),
        Spec(Regex("""(?i)\blpcm\b"""), "LPCM", Kind.AUDIO),
        Spec(Regex("""(?i)\bdub\b|дубляж|дублирован"""), "Dub", Kind.AUDIO),
        Spec(Regex("""(?i)\bmvo\b|многоголос"""), "MVO", Kind.AUDIO),
        Spec(Regex("""(?i)\bdvo\b|двухголос"""), "DVO", Kind.AUDIO),
        Spec(Regex("""(?i)\bavo\b|авторск"""), "AVO", Kind.AUDIO),
        Spec(Regex("""(?i)\boriginal\b"""), "Original", Kind.AUDIO),
        Spec(Regex("""(?i)\bsub(?:s|titles)?\b|субтитр"""), "Sub", Kind.AUDIO),
        Spec(Regex("""(?i)\bh\.?265\b|\bx\.?265\b|\bhevc\b"""), "HEVC", Kind.VIDEO),
        Spec(Regex("""(?i)\bh\.?264\b|\bx\.?264\b|\bavc\b"""), "H.264", Kind.VIDEO),
        Spec(Regex("""(?i)\bmpeg[\s.\-]*2\b"""), "MPEG-2", Kind.VIDEO),
        Spec(Regex("""(?i)\bmpeg[\s.\-]*4\b|\bxvid\b|\bdivx\b"""), "MPEG-4", Kind.VIDEO),
        Spec(Regex("""(?i)\bvc[\s.\-]*1\b"""), "VC-1", Kind.VIDEO),
        Spec(Regex("""(?i)\bav1\b"""), "AV1", Kind.VIDEO),
        Spec(Regex("""(?i)\bvp9\b"""), "VP9", Kind.VIDEO),
        Spec(Regex("""(?i)\bweb[\s.\-]*dl(?:rip)?\b"""), "WEB-DL", Kind.QUALITY),
        Spec(Regex("""(?i)\bweb[\s.\-]*rip\b"""), "WEBRip", Kind.QUALITY),
        Spec(Regex("""(?i)\bblu[\s.\-]*ray\b|\bbluray\b"""), "BluRay", Kind.QUALITY),
        Spec(Regex("""(?i)\bbdremux\b|\bremux\b"""), "Remux", Kind.QUALITY),
        Spec(Regex("""(?i)\bbdrip\b"""), "BDRip", Kind.QUALITY),
        Spec(Regex("""(?i)\bhdrip\b"""), "HDRip", Kind.QUALITY),
        Spec(Regex("""(?i)\bdvdrip\b"""), "DVDRip", Kind.QUALITY),
        Spec(Regex("""(?i)\bhdtv(?:rip)?\b"""), "HDTV", Kind.QUALITY),
        Spec(Regex("""(?i)\bdvd\s*9\b|\bdvd9\b"""), "DVD9", Kind.QUALITY),
        Spec(Regex("""(?i)\bdvd\s*5\b|\bdvd5\b"""), "DVD5", Kind.QUALITY),
        Spec(Regex("""(?i)\br5\b"""), "R5", Kind.QUALITY),
        Spec(Regex("""(?i)\b2160p\b"""), "2160p", Kind.QUALITY),
        Spec(Regex("""(?i)\b1080p\b"""), "1080p", Kind.QUALITY),
        Spec(Regex("""(?i)\b720p\b"""), "720p", Kind.QUALITY),
        Spec(Regex("""(?i)\b4k\b"""), "4K", Kind.QUALITY),
        Spec(Regex("""(?i)\buhd\b"""), "UHD", Kind.QUALITY),
        Spec(Regex("""(?i)\bhdr10\b"""), "HDR10", Kind.QUALITY),
        Spec(Regex("""(?i)\bhdr\b"""), "HDR", Kind.QUALITY),
        Spec(Regex("""(?i)\b10bit\b"""), "10bit", Kind.QUALITY),
        Spec(Regex("""(?i)\b8bit\b"""), "8bit", Kind.QUALITY),
        Spec(Regex("""(?i)\bsdr\b"""), "SDR", Kind.QUALITY),
        Spec(Regex("""(?i)\bntsc\b"""), "NTSC", Kind.QUALITY),
        Spec(Regex("""(?i)\bpal\b"""), "PAL", Kind.QUALITY),
    )

    fun parse(titleRaw: String): Parsed {
        val hits = ArrayList<Hit>()
        for (spec in specs) {
            for (match in spec.regex.findAll(titleRaw)) {
                hits.add(Hit(match.range.first, match.range.last + 1, spec.label, spec.kind))
            }
        }
        hits.sortWith(compareBy<Hit> { it.start }.thenByDescending { it.end - it.start })
        val kept = ArrayList<Hit>()
        for (hit in hits) {
            if (kept.any { it.start < hit.end && hit.start < it.end }) continue
            kept.add(hit)
        }
        kept.sortBy { it.start }
        return Parsed(
            quality = line(kept, Kind.QUALITY),
            video = line(kept, Kind.VIDEO),
            audio = line(kept, Kind.AUDIO),
        )
    }

    private fun line(hits: List<Hit>, kind: Kind): String =
        hits.filter { it.kind == kind }.map { it.label }.distinct().joinToString(", ")
}
