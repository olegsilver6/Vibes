package com.vibex.vibes.domain.autoplay

object PlaybackCompletion {
    const val WATCHED_PERCENT = 94
    const val UNWATCHED_MAX_PERCENT = WATCHED_PERCENT - 1 // 93
    const val MOVIE_WATCHED_PERCENT = 90
    const val MOVIE_UNWATCHED_MAX_PERCENT = MOVIE_WATCHED_PERCENT - 1 // 89
    const val MIN_CONTINUE_START_MS = 120_000L
    const val MIN_CONTINUE_SHORT_PERCENT = 5
    const val MIN_CONTINUE_FLOOR_MS = 1_000L

    fun watchedPercent(isTv: Boolean): Int =
        if (isTv) WATCHED_PERCENT else MOVIE_WATCHED_PERCENT

    fun unwatchedMaxPercent(isTv: Boolean): Int =
        if (isTv) UNWATCHED_MAX_PERCENT else MOVIE_UNWATCHED_MAX_PERCENT

    fun minContinueStartMs(durationMs: Long): Long {
        if (durationMs <= 0L) return MIN_CONTINUE_START_MS
        val fivePercentMs = (durationMs * MIN_CONTINUE_SHORT_PERCENT.toLong()) / 100L
        val onePercentCeilMs = (durationMs + 99L) / 100L
        return maxOf(
            onePercentCeilMs,
            minOf(MIN_CONTINUE_START_MS, fivePercentMs)
        ).coerceAtLeast(MIN_CONTINUE_FLOOR_MS)
    }

    fun hasStartedMeaningfully(positionMs: Long, durationMs: Long): Boolean =
        positionMs >= minContinueStartMs(durationMs)

    fun shouldShowInProgressPercent(
        isTv: Boolean,
        positionMs: Long,
        durationMs: Long,
        progressPercent: Int
    ): Boolean =
        progressPercent in 1..unwatchedMaxPercent(isTv) &&
            hasStartedMeaningfully(positionMs, durationMs)

    fun isWatched(
        positionMs: Long,
        durationMs: Long,
        outroStartMs: Long?,
        isTv: Boolean
    ): Boolean {
        if (durationMs <= 0L) return false
        // Prefer real outro/credits start timestamp when sane (>= 70% of runtime)
        if (outroStartMs != null &&
            outroStartMs > 60_000L &&
            outroStartMs < durationMs &&
            outroStartMs >= (durationMs * 70L) / 100L
        ) {
            return positionMs >= (outroStartMs - 20_000L).coerceAtLeast(0L)
        }
        val remaining = (durationMs - positionMs).coerceAtLeast(0L)
        if (durationMs <= 300_000L) {
            return (positionMs * 100L) / durationMs >= watchedPercent(isTv).toLong()
        }
        val creditsWindowMs = if (isTv) {
            ((durationMs * 6L) / 100L).coerceIn(60_000L, 150_000L)
        } else {
            ((durationMs * 10L) / 100L).coerceIn(120_000L, 780_000L)
        }
        return remaining <= creditsWindowMs
    }

    fun effectiveProgressPercent(
        positionMs: Long,
        durationMs: Long,
        outroStartMs: Long?,
        isTv: Boolean
    ): Int {
        if (durationMs <= 0L) return 0
        if (isWatched(positionMs, durationMs, outroStartMs, isTv)) return 100
        return ((positionMs * 100L) / durationMs).toInt().coerceIn(0, unwatchedMaxPercent(isTv))
    }
}
