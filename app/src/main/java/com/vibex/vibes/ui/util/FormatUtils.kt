package com.vibex.vibes.ui.util

import java.util.Locale

object FormatUtils {
    fun formatRating(rating: Double): String =
        if (rating > 0.0) String.format(Locale.US, "%.1f", rating) else "—"

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 МБ"
        val gb = bytes / (1024.0 * 1024.0 * 1024.0)
        return if (gb >= 1.0) {
            String.format(Locale.US, "%.1f ГБ", gb)
        } else {
            val mb = bytes / (1024.0 * 1024.0)
            String.format(Locale.US, "%.0f МБ", mb)
        }
    }

    fun formatMb(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f МБ", mb)
    }

    fun formatSpeedMbps(mbps: Double): String =
        String.format(Locale.US, "%.1f Мбит/с", mbps.coerceAtLeast(0.0))

    fun formatSpeedBytesPerSec(bytesPerSec: Double): String {
        val mbPerSec = bytesPerSec / (1024.0 * 1024.0)
        return if (mbPerSec >= 1.0) {
            String.format(Locale.US, "%.1f МБ/с", mbPerSec)
        } else {
            String.format(Locale.US, "%.0f КБ/с", (bytesPerSec / 1024.0).coerceAtLeast(0.0))
        }
    }

    fun formatDurationMs(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun formatRuntimeMinutes(minutes: Int): String {
        if (minutes <= 0) return ""
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h > 0 && m > 0 -> "${h}ч ${m}м"
            h > 0 -> "${h}ч"
            else -> "${m}м"
        }
    }

    fun episodeCode(season: Int, episode: Int): String =
        if (season > 0 && episode > 0) "S$season E$episode" else ""
}
