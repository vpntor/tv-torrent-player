package tvtp.node.util

private val TAG_PATTERN = Regex(
    """(?i)(WEB-?DL|WEBRip|BluRay|BDRip|HDRip|DVDRip|HDTV|2160p|1080p|720p|480p|4K|UHD|HDR10|HDR|HEVC|H\.?265|H\.?264|x265|x264|10bit|8bit|REMUX|IMAX)""",
)

fun extractQualityTags(titleRaw: String): List<String> {
    return TAG_PATTERN.findAll(titleRaw).map { it.value.uppercase().replace("H.264", "H264").replace("H.265", "HEVC") }
        .distinct()
        .take(12)
        .toList()
}
