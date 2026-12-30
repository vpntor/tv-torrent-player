package org.tvtorrentplayer.tv.playback

import com.frostwire.jlibtorrent.TorrentInfo

private val VIDEO_EXTENSIONS = setOf(
    "mkv", "mp4", "avi", "m4v", "webm", "mov", "ts", "m2ts",
    "vob", "mpg", "mpeg",
)

private val RESOLUTION_NUMBERS = setOf(240, 360, 480, 540, 576, 720)

private val SEASON_AND_EPISODE = Regex(
    """(?<![0-9A-Za-z])S(\d{1,2})E(\d{1,3})(?!\d)""",
    RegexOption.IGNORE_CASE,
)
private val SEASON_BY_X = Regex(
    """(?<![0-9A-Za-z])(\d{1,2})x(\d{1,3})(?!\d)""",
    RegexOption.IGNORE_CASE,
)
private val EPISODE_MARK = Regex(
    """(?<![0-9A-Za-z])(?:episode|ep|e)[ ._-]*(\d{1,3})(?!\d)""",
    RegexOption.IGNORE_CASE,
)
private val BARE_NUMBER = Regex("""(?<![0-9A-Za-z])(\d{1,3})(?![0-9A-Za-z])""")

data class SelectedTorrentFile(
    val index: Int,
    val path: String,
    val size: Long,
)

object TorrentFileSelector {

    fun selectLargestVideo(torrentInfo: TorrentInfo): SelectedTorrentFile? {
        val files = torrentInfo.files()
        var best: SelectedTorrentFile? = null
        for (i in 0 until files.numFiles()) {
            val path = files.filePath(i)
            if (isSamplePath(path)) continue
            if (!isVideoPath(path)) continue
            val size = files.fileSize(i)
            if (best == null || size > best.size) {
                best = SelectedTorrentFile(i, path, size)
            }
        }
        return best
    }

    fun selectLargestVideo(files: List<SelectedTorrentFile>): SelectedTorrentFile? {
        var best: SelectedTorrentFile? = null
        for (file in files) {
            if (isSamplePath(file.path)) continue
            if (!isVideoPath(file.path)) continue
            if (best == null || file.size > best.size) {
                best = file
            }
        }
        return best
    }

    fun listPlayableVideos(torrentInfo: TorrentInfo): List<SelectedTorrentFile> {
        val storage = torrentInfo.files()
        val count = storage.numFiles()
        val files = ArrayList<SelectedTorrentFile>(count)
        for (i in 0 until count) {
            files.add(SelectedTorrentFile(i, storage.filePath(i), storage.fileSize(i)))
        }
        return listPlayableVideos(files)
    }

    fun listPlayableVideos(files: List<SelectedTorrentFile>): List<SelectedTorrentFile> {
        return files
            .filter { isPlayableVideo(it.path) }
            .sortedBy { pickerOrder(it) }
    }

    fun isSamplePath(path: String): Boolean {
        val lower = path.lowercase()
        if (lower.contains("sample")) return true
        val segments = lower.split('/', '\\')
        return segments.any { it == "sample" || it.contains("sample") }
    }

    internal fun isVideoPath(path: String): Boolean {
        val ext = path.substringAfterLast('.', "").lowercase()
        return ext in VIDEO_EXTENSIONS
    }

    private fun isPlayableVideo(path: String): Boolean {
        return !isSamplePath(path) && isVideoPath(path)
    }

    private fun pickerOrder(file: SelectedTorrentFile): PickerOrder {
        val mark = episodeMark(file.path)
        return if (mark == null) {
            PickerOrder(unnumbered = true, season = 0, episode = 0, path = file.path)
        } else {
            PickerOrder(
                unnumbered = false,
                season = mark.season,
                episode = mark.episode,
                path = file.path,
            )
        }
    }

    private fun fileName(path: String): String {
        val cut = maxOf(path.lastIndexOf('/'), path.lastIndexOf('\\'))
        return if (cut >= 0) path.substring(cut + 1) else path
    }

    private fun episodeMark(path: String): EpisodeMark? {
        val seasonEp = SEASON_AND_EPISODE.find(path)
        if (seasonEp != null) {
            return EpisodeMark(seasonEp.groupValues[1].toInt(), seasonEp.groupValues[2].toInt())
        }
        val byX = SEASON_BY_X.find(path)
        if (byX != null) {
            return EpisodeMark(byX.groupValues[1].toInt(), byX.groupValues[2].toInt())
        }
        val marked = EPISODE_MARK.find(path)
        if (marked != null) return EpisodeMark(season = 1, episode = marked.groupValues[1].toInt())
        val bare = firstBareEpisode(fileName(path)) ?: return null
        return EpisodeMark(season = 1, episode = bare)
    }

    private fun firstBareEpisode(name: String): Int? {
        for (match in BARE_NUMBER.findAll(name)) {
            val value = match.groupValues[1].toInt()
            if (value in RESOLUTION_NUMBERS) continue
            val tokenStart = match.range.first
            val tokenEnd = match.range.last
            if (isAudioChannel(name, tokenStart, tokenEnd)) continue
            if (isBitDepth(name, tokenEnd)) continue
            return value
        }
        return null
    }

    private fun isAudioChannel(name: String, start: Int, endInclusive: Int): Boolean {
        val after = endInclusive + 1
        if (after + 1 < name.length && name[after] == '.' && name[after + 1].isDigit()) {
            return true
        }
        return start >= 2 && name[start - 1] == '.' && name[start - 2].isDigit()
    }

    private fun isBitDepth(name: String, endInclusive: Int): Boolean {
        var index = endInclusive + 1
        if (index < name.length && name[index] in " ._-") index += 1
        if (!name.regionMatches(index, "bit", 0, 3, ignoreCase = true)) return false
        val after = index + 3
        return after == name.length || !name[after].isLetterOrDigit()
    }

    private data class EpisodeMark(val season: Int, val episode: Int)

    private data class PickerOrder(
        val unnumbered: Boolean,
        val season: Int,
        val episode: Int,
        val path: String,
    ) : Comparable<PickerOrder> {
        override fun compareTo(other: PickerOrder): Int {
            val byNumbered = unnumbered.compareTo(other.unnumbered)
            if (byNumbered != 0) return byNumbered
            val bySeason = season.compareTo(other.season)
            if (bySeason != 0) return bySeason
            val byEpisode = episode.compareTo(other.episode)
            if (byEpisode != 0) return byEpisode
            return path.compareTo(other.path)
        }
    }
}
