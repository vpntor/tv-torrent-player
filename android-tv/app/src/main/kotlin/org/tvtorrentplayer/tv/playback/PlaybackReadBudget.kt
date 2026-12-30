package org.tvtorrentplayer.tv.playback

object PlaybackReadBudget {
    private const val MIB = 1_048_576
    const val SLOW_READ_MS = 180L
    const val MAX_LOOKAHEAD = 128L * MIB

    fun playerBytes(heap: Long): Int = when {
        heap >= 256L * MIB -> 64
        heap >= 192L * MIB -> 56
        heap >= 128L * MIB -> 36
        else -> 24
    } * MIB

    fun historyExtra(ahead: Long): Long = (ahead - 64L * MIB).coerceIn(0, 32L * MIB)

    fun downloadLimit(
        fileBytes: Long,
        durationMs: Long,
        contiguous: Long,
        sinceSlowReadMs: Long,
        active: Boolean,
    ): Int {
        if (!active || fileBytes <= 0L) return 0

        if (durationMs <= 0L) return when {
            contiguous < 32L * MIB -> 0
            sinceSlowReadMs in 0 until 6_000L -> MIB / 2
            else -> 4 * MIB
        }
        val rate = (fileBytes.toDouble() * 1000 / durationMs).toLong().coerceIn(1L, Int.MAX_VALUE / 3L)
        val reserve = contiguous.coerceAtLeast(0L)
        if (sinceSlowReadMs in 0 until 6_000L && reserve >= maxOf(8L * MIB, rate * 6)) {

            return MIB / 2
        }
        if (reserve < rate * 5) return maxOf(5L * MIB, rate * 2).toInt()
        if (sinceSlowReadMs in 0 until 45_000L || reserve >= rate * 30) {
            return maxOf(2L * MIB, rate + rate / 4).toInt()
        }
        return maxOf(4L * MIB, rate + rate / 2).toInt()
    }
}
