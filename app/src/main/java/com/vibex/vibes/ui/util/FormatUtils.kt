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
        if (season > 0 && episode > 0) "Сезон $season, Серия $episode" else ""

    private val COMMON_COUNTRY_NAMES_RU = mapOf(
        "US" to "США",
        "GB" to "Великобритания",
        "KR" to "Южная Корея",
        "AE" to "ОАЭ",
        "CZ" to "Чехия",
        "HK" to "Гонконг",
        "TW" to "Тайвань",
        "SU" to "СССР"
    )

    private val RU_LOCALE = Locale("ru")

    fun formatCountry(iso: String, fallbackName: String = ""): String {
        val code = iso.trim().uppercase(Locale.US)
        if (code.isNotEmpty()) {
            COMMON_COUNTRY_NAMES_RU[code]?.let { return it }
            val localized = Locale("", code).getDisplayCountry(RU_LOCALE).trim()
            if (localized.isNotEmpty() && !localized.equals(code, ignoreCase = true)) {
                return localized
            }
        }
        return fallbackName.trim().ifBlank { code }
    }

    fun formatCountriesLine(countries: List<String>): String {
        val list = countries
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(3)
        return if (list.isNotEmpty()) "Страна: ${list.joinToString(", ")}" else ""
    }

    fun formatDirectorLine(
        isTv: Boolean,
        directors: List<String>,
        creators: List<String>
    ): String {
        val cleanDirectors = directors.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val cleanCreators = creators.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val (roleNames, singular, plural) = if (isTv) {
            if (cleanCreators.isNotEmpty()) Triple(cleanCreators, "Создатель", "Создатели")
            else Triple(cleanDirectors, "Режиссёр", "Режиссёры")
        } else {
            if (cleanDirectors.isNotEmpty()) Triple(cleanDirectors, "Режиссёр", "Режиссёры")
            else Triple(cleanCreators, "Создатель", "Создатели")
        }
        if (roleNames.isEmpty()) return ""
        val label = if (roleNames.size > 1) plural else singular
        return "$label: ${roleNames.take(2).joinToString(", ")}"
    }
}
