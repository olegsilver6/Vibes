package com.vibex.vibes.ui.details

import com.vibex.vibes.data.jacred.JacRedResult
import com.vibex.vibes.domain.autoplay.AnalyzedRelease
import com.vibex.vibes.domain.autoplay.AutoplayRanker
import kotlin.math.ln

enum class TorrentSortMode(val label: String) {
    BEST("Лучшие"),
    SEEDS_DESC("Сиды ↓"),
    SIZE_DESC("Размер ↓"),
    SIZE_ASC("Размер ↑");

    fun next(): TorrentSortMode = entries[(ordinal + 1) % entries.size]
}

enum class TorrentQualityFilter(val label: String, val resolution: Int?) {
    ALL("Все", null),
    UHD_4K("4K", 2160),
    FHD_1080("1080p", 1080),
    HD_720("720p", 720)
}

enum class TorrentAudioFilter(val label: String) {
    ALL("Любая"),
    DUB("Дубляж"),
    RUS("Русская"),
    ORIGINAL("Оригинал")
}

data class TorrentPickerEntry(
    val item: JacRedResult,
    val analyzed: AnalyzedRelease,
    val hasDv: Boolean,
    val hasOriginalTrack: Boolean,
    val smartScore: Double
) {
    val isHdrOrDv: Boolean
        get() = analyzed.isHdr || hasDv
}

object TorrentPickerFilter {

    private val RE_DV = Regex("""dolby\s*vision|\bdovi\b|\bdv\b""", RegexOption.IGNORE_CASE)
    private val RE_ORIG_TITLE = Regex("""\b(eng|english|orig|original|sub)\b|ориг|англ""", RegexOption.IGNORE_CASE)

    fun prepare(results: List<JacRedResult>): List<TorrentPickerEntry> = results.map { item ->
        val analyzed = AutoplayRanker.analyze(item)
        val hasDv = analyzed.isDvOnly || RE_DV.containsMatchIn(item.title)
        val hasOriginalTrack = analyzed.audio.any { it.lang.isNotEmpty() && it.lang != "rus" } ||
            RE_ORIG_TITLE.containsMatchIn(item.title)
        val resBonus = when {
            analyzed.resolution >= 2160 -> 14.0
            analyzed.resolution >= 1080 -> 9.0
            analyzed.resolution >= 720 -> 4.0
            else -> 0.0
        }
        val audioBonus = (if (analyzed.rusAudioCount > 0) 6.0 else 0.0) +
            (if (analyzed.isDub) 4.0 else 0.0)
        val hdrBonus = if (analyzed.isHdr || hasDv) 2.5 else 0.0
        val seedsScore = ln((analyzed.seeds.coerceAtLeast(0) + 1).toDouble()) / ln(10.0) * 10.0
        TorrentPickerEntry(
            item = item,
            analyzed = analyzed,
            hasDv = hasDv,
            hasOriginalTrack = hasOriginalTrack,
            smartScore = seedsScore + resBonus + audioBonus + hdrBonus
        )
    }

    fun availableQualities(entries: List<TorrentPickerEntry>): List<TorrentQualityFilter> {
        val present = buildList {
            add(TorrentQualityFilter.ALL)
            if (entries.any { it.analyzed.resolution >= 2160 }) add(TorrentQualityFilter.UHD_4K)
            if (entries.any { it.analyzed.resolution in 1080..2159 }) add(TorrentQualityFilter.FHD_1080)
            if (entries.any { it.analyzed.resolution in 720..1079 }) add(TorrentQualityFilter.HD_720)
        }
        return present
    }

    fun hasHdrMix(entries: List<TorrentPickerEntry>): Boolean {
        val hdrCount = entries.count { it.isHdrOrDv }
        return hdrCount in 1 until entries.size
    }

    fun availableAudioFilters(entries: List<TorrentPickerEntry>): List<TorrentAudioFilter> {
        val total = entries.size
        if (total == 0) return listOf(TorrentAudioFilter.ALL)
        return buildList {
            add(TorrentAudioFilter.ALL)
            val dubCount = entries.count { it.analyzed.isDub }
            if (dubCount in 1 until total) add(TorrentAudioFilter.DUB)
            val rusCount = entries.count { it.analyzed.rusAudioCount > 0 }
            if (rusCount in 1 until total) add(TorrentAudioFilter.RUS)
            val origCount = entries.count { it.hasOriginalTrack }
            if (origCount in 1 until total) add(TorrentAudioFilter.ORIGINAL)
        }
    }

    fun apply(
        entries: List<TorrentPickerEntry>,
        sortMode: TorrentSortMode = TorrentSortMode.BEST,
        qualityFilter: TorrentQualityFilter = TorrentQualityFilter.ALL,
        hdrOnly: Boolean = false,
        audioFilter: TorrentAudioFilter = TorrentAudioFilter.ALL
    ): List<TorrentPickerEntry> {
        val filtered = entries.filter { entry ->
            val qualityOk = when (qualityFilter) {
                TorrentQualityFilter.ALL -> true
                TorrentQualityFilter.UHD_4K -> entry.analyzed.resolution >= 2160
                TorrentQualityFilter.FHD_1080 -> entry.analyzed.resolution in 1080..2159
                TorrentQualityFilter.HD_720 -> entry.analyzed.resolution in 720..1079
            }
            if (!qualityOk) return@filter false
            if (hdrOnly && !entry.isHdrOrDv) return@filter false
            val audioOk = when (audioFilter) {
                TorrentAudioFilter.ALL -> true
                TorrentAudioFilter.DUB -> entry.analyzed.isDub
                TorrentAudioFilter.RUS -> entry.analyzed.rusAudioCount > 0
                TorrentAudioFilter.ORIGINAL -> entry.hasOriginalTrack
            }
            audioOk
        }

        return when (sortMode) {
            TorrentSortMode.BEST -> filtered.sortedWith(
                compareByDescending<TorrentPickerEntry> { it.smartScore }
                    .thenByDescending { it.analyzed.seeds }
                    .thenByDescending { it.item.size }
            )
            TorrentSortMode.SEEDS_DESC -> filtered.sortedWith(
                compareByDescending<TorrentPickerEntry> { it.analyzed.seeds }
                    .thenByDescending { it.analyzed.resolution }
                    .thenByDescending { it.item.size }
            )
            TorrentSortMode.SIZE_DESC -> filtered.sortedWith(
                compareByDescending<TorrentPickerEntry> { it.item.size }
                    .thenByDescending { it.analyzed.seeds }
            )
            TorrentSortMode.SIZE_ASC -> filtered.sortedWith(
                compareBy<TorrentPickerEntry> { if (it.item.size > 0L) 0 else 1 }
                    .thenBy { it.item.size }
                    .thenByDescending { it.analyzed.seeds }
            )
        }
    }
}
