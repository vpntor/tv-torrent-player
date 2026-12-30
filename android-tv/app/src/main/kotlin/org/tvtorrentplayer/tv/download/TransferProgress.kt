package org.tvtorrentplayer.tv.download

enum class TransferPhase {
    PREPARING, CHECKING, QUEUED, PAUSED, CONNECTING, NO_SOURCES, WAITING, DOWNLOADING,
    BUFFERED, SAVING, SAVED, MISSING, DELETE_PENDING, FAILED,
}

data class TransferProgress(
    val phase: TransferPhase,
    val percent: Int = 0,
    val rate: Long = 0L,
    val partial: Boolean = false,
    val upload: Int = 0,
)

data class TransferSnapshot(
    val infoHash: String,
    val target: SaveTarget,
    val total: TransferProgress,
    val files: Map<Int, TransferProgress>,
    val mixedStorage: Boolean = false,
) {
    companion object {

        internal fun combine(items: List<TransferSnapshot>): TransferSnapshot {
            if (items.size == 1) return items.single()
            val selected = items.firstOrNull { it.total.phase == TransferPhase.DOWNLOADING }
                ?: items.firstOrNull { it.total.phase != TransferPhase.SAVED && it.total.phase != TransferPhase.BUFFERED }
                ?: items.firstOrNull { it.total.phase == TransferPhase.BUFFERED }
                ?: items.first()
            return selected.copy(
                files = items.flatMap { it.files.entries }.associate { it.toPair() },
                mixedStorage = items.any { it.target != selected.target },
            )
        }

        fun pending(infoHash: String, target: SaveTarget, indexes: Collection<Int>, phase: TransferPhase = TransferPhase.PREPARING): TransferSnapshot {
            val pending = TransferProgress(phase)
            return TransferSnapshot(infoHash, target, pending, indexes.associateWith { pending })
        }
    }
}

internal data class TransferSample(
    val bytes: LongArray,
    val rate: Long,
    val upload: Int,
    val peers: Int,
    val finished: Boolean,
    val overridePhase: TransferPhase? = null,
    val checked: Int = 0,
    val pendingWrites: Set<Int> = emptySet(),
)

internal class TransferMeter {
    private data class Reading(val at: Long, val bytes: Map<Int, Long>)
    private data class History(val entry: LibraryEntry, val samples: ArrayDeque<Reading> = ArrayDeque())
    private val histories = mutableMapOf<SaveTarget, History>()

    fun measure(entry: LibraryEntry, target: SaveTarget, sample: TransferSample, now: Long): TransferSnapshot {

        val receiving = sample.peers > 0 && sample.overridePhase == null
        val history = histories[target]?.takeIf { it.entry === entry }
            ?: History(entry).also { histories[target] = it }
        val samples = history.samples
        if (!receiving) samples.clear()
        val limits = entry.files.associate { it.index to (it.storeBytes.takeIf { n -> n > 0L } ?: it.sizeBytes) }
        val have = entry.files.associate { file ->
            file.index to file.verifiedBytes(sample.bytes).coerceIn(0L, limits.getValue(file.index))
        }

        while (samples.size > 1 && now - samples[1].at >= 6000L) samples.removeFirst()
        val baseline = samples.firstOrNull()?.takeIf { now - it.at in 1L..45_000L }
        if (receiving) samples.addLast(Reading(now, have))
        val unfinished = entry.files.filter { have.getValue(it.index) < limits.getValue(it.index) }
        fun progress(bytes: Long, limit: Long, partial: Boolean, rate: Long, queued: Boolean, saving: Boolean): TransferProgress {
            val phase = when {
                sample.overridePhase == TransferPhase.CHECKING -> TransferPhase.CHECKING
                sample.overridePhase == TransferPhase.FAILED -> TransferPhase.FAILED
                saving && bytes >= limit -> TransferPhase.SAVING
                !partial && limit > 0L && bytes >= limit -> TransferPhase.SAVED
                sample.overridePhase != null -> sample.overridePhase
                partial && (sample.finished || (limit > 0L && bytes >= limit)) -> TransferPhase.BUFFERED
                rate > 0 -> TransferPhase.DOWNLOADING
                queued -> TransferPhase.QUEUED
                sample.peers == 0 && bytes > 0L -> TransferPhase.NO_SOURCES
                sample.peers == 0 -> TransferPhase.CONNECTING
                else -> TransferPhase.WAITING
            }
            val percent = when {
                phase == TransferPhase.CHECKING -> sample.checked
                phase == TransferPhase.SAVED || phase == TransferPhase.BUFFERED -> 100
                limit <= 0 -> 0
                else -> (100.0 * bytes / limit).toInt().coerceIn(0, 99)
            }
            return TransferProgress(phase, percent, rate, partial, sample.upload)
        }
        val files = entry.files.associate { file ->
            val index = file.index
            val value = have.getValue(index)
            val limit = limits.getValue(index)
            val before = baseline?.bytes?.get(index)
            val rate = when {
                value >= limit || !receiving -> 0L
                unfinished.size == 1 -> sample.rate
                baseline == null || before == null -> 0L
                else -> (value - before).coerceAtLeast(0L) * 1000L / (now - baseline.at)
            }
            index to progress(value, limit, file.storeBytes > 0L, rate,
                saving = index in sample.pendingWrites,
                queued = unfinished.size > 1 && file != unfinished.first() && value == 0L)
        }
        val total = progress(have.values.sum(), limits.values.sum(), entry.files.any { it.storeBytes > 0L },
            if (receiving) sample.rate else 0L, queued = false, saving = sample.pendingWrites.isNotEmpty())
        return TransferSnapshot(entry.infoHash, target, total, files)
    }
}
