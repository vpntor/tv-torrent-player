package org.tvtorrentplayer.tv.series

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.tvtorrentplayer.tv.playback.PlaybackCheckpoint
import java.io.File

class EpisodeProgressStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = true }
    private val lock = Any()
    private var state: ProgressFile = read()

    fun restartAll(infoHash: String, releaseUrl: String) {
        points(infoHash).keys.forEach { index -> restart(infoHash, index, releaseUrl) }
    }

    fun restart(infoHash: String, fileIndex: Int, releaseUrl: String) {
        if (infoHash.isBlank() || fileIndex < 0) return
        val previous = point(infoHash, fileIndex)
        remember(
            infoHash = infoHash,
            fileIndex = fileIndex,
            positionMs = PlaybackCheckpoint.positionAfterRestart(),
            durationMs = previous?.durationMs,
            releaseUrl = releaseUrl,
            playbackByte = null,
            fileSizeBytes = previous?.fileSizeBytes,
        )
    }

    fun remember(
        infoHash: String,
        fileIndex: Int,
        positionMs: Long,
        durationMs: Long?,
        releaseUrl: String,
        playbackByte: Long? = null,
        fileSizeBytes: Long? = null,
    ) {
        if (infoHash.isBlank() || fileIndex < 0) return
        val hash = infoHash.lowercase()
        synchronized(lock) {
            val kept = state.points.filterNot { it.infoHash == hash && it.fileIndex == fileIndex }
            val point = StoredPoint(
                infoHash = hash,
                fileIndex = fileIndex,
                positionMs = positionMs.coerceAtLeast(0L),
                durationMs = durationMs?.takeIf { it > 0L },

                updatedAtMs = maxOf(System.currentTimeMillis(), (state.points.maxOfOrNull { it.updatedAtMs } ?: 0L) + 1),
                playbackByte = playbackByte?.takeIf { it > 0L },
                fileSizeBytes = fileSizeBytes?.takeIf { it > 0L },
            )
            val plans = if (releaseUrl.isBlank()) {
                state.plans
            } else {
                state.plans.map { plan ->
                    if (plan.releaseUrl == releaseUrl) plan.copy(infoHash = hash) else plan
                }
            }
            state = state.copy(points = kept + point, plans = plans)
            write()
        }
    }

    fun savePlan(releaseUrl: String, infoHash: String, slots: List<StoredSlot>) {
        if (releaseUrl.isBlank() || infoHash.isBlank() || slots.isEmpty()) return
        synchronized(lock) {
            val plan = StoredPlan(releaseUrl, infoHash.lowercase(), slots)
            state = state.copy(plans = state.plans.filterNot { it.releaseUrl == releaseUrl } + plan)
            write()
        }
    }

    fun plan(releaseUrl: String): EpisodePlan? {
        val stored = synchronized(lock) { state.plans.firstOrNull { it.releaseUrl == releaseUrl } } ?: return null
        if (stored.slots.isEmpty()) return null
        return EpisodePlan(
            infoHash = stored.infoHash,
            slots = stored.slots.map { EpisodeSlot(it.fileIndex, it.season, it.episode) },
            labels = stored.slots.associate { it.fileIndex to it.label },
        )
    }

    fun points(infoHash: String): Map<Int, WatchPoint> {
        val hash = infoHash.lowercase()
        val rows = synchronized(lock) { state.points.filter { it.infoHash == hash } }
        return rows.associate { point ->
            point.fileIndex to WatchPoint(
                positionMs = point.positionMs,
                durationMs = point.durationMs,
                updatedAtMs = point.updatedAtMs,
                playbackByte = point.playbackByte,
                fileSizeBytes = point.fileSizeBytes,
            )
        }
    }

    fun point(infoHash: String, fileIndex: Int): WatchPoint? = points(infoHash)[fileIndex]

    fun continueLabel(releaseUrl: String): String? {
        val saved = plan(releaseUrl) ?: return null
        val start = EpisodeWatchProgress.nextStart(saved.slots, points(saved.infoHash)) ?: return null
        return saved.labels[start.fileIndex]?.takeIf { it.isNotBlank() }
    }

    private fun read(): ProgressFile {
        if (!file.exists()) return ProgressFile()
        return try {
            json.decodeFromString(ProgressFile.serializer(), file.readText())
        } catch (_: Exception) {
            ProgressFile()
        }
    }

    private fun write() {
        file.parentFile?.mkdirs()
        file.writeText(json.encodeToString(state))
    }
}

data class EpisodePlan(
    val infoHash: String,
    val slots: List<EpisodeSlot>,
    val labels: Map<Int, String>,
)

@Serializable
data class StoredSlot(
    val fileIndex: Int,
    val season: Int? = null,
    val episode: Int = 0,
    val label: String = "",
)

@Serializable
private data class StoredPoint(
    val infoHash: String,
    val fileIndex: Int,
    val positionMs: Long,
    val durationMs: Long? = null,
    val updatedAtMs: Long,
    val playbackByte: Long? = null,
    val fileSizeBytes: Long? = null,
)

@Serializable
private data class StoredPlan(
    val releaseUrl: String,
    val infoHash: String,
    val slots: List<StoredSlot>,
)

@Serializable
private data class ProgressFile(
    val points: List<StoredPoint> = emptyList(),
    val plans: List<StoredPlan> = emptyList(),
)
