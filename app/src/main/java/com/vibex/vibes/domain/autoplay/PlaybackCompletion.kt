package com.vibex.vibes.domain.autoplay

object PlaybackCompletion {
    const val WATCHED_PERCENT = 95
    const val UNWATCHED_MAX_PERCENT = WATCHED_PERCENT - 1 // 94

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
            return (positionMs * 100L) / durationMs >= WATCHED_PERCENT.toLong()
        }
        val creditsWindowMs = if (isTv) {
            ((durationMs * 6L) / 100L).coerceIn(60_000L, 150_000L)
        } else {
            ((durationMs * 7L) / 100L).coerceIn(120_000L, 360_000L)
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
        return ((positionMs * 100L) / durationMs).toInt().coerceIn(0, UNWATCHED_MAX_PERCENT)
    }
}
