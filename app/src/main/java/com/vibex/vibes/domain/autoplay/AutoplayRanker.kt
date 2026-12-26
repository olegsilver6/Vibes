package com.vibex.vibes.domain.autoplay

import com.vibex.vibes.data.jacred.JacRedResult
import com.vibex.vibes.data.settings.AudioPreference
import com.vibex.vibes.data.settings.TorrentSizePreset
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

sealed interface SeasonCoverage {
    data object FullSeason : SeasonCoverage
    data class Range(val from: Int, val to: Int, val total: Int = 0) : SeasonCoverage
}

enum class CoverageResult { YES, NO, MAYBE }

data class TrackInfo(
    val lang: String,
    val title: String,
    val isText: Boolean = true
)

data class AnalyzedRelease(
    val item: JacRedResult,
    val key: String,
    val title: String,
    val hasFfprobe: Boolean,
    val codec: String,
    val width: Int,
    val resolution: Int,
    val isHdr: Boolean,
    val isDvOnly: Boolean,
    val isBadCam: Boolean,
    val isLegacyRip: Boolean = false,
    val isDub: Boolean,
    val rusAudioCount: Int,
    val audio: List<TrackInfo>,
    val subs: List<TrackInfo>,
    val size: Long,
    val seeds: Int,
    val coverage: Map<Int, SeasonCoverage>?,
    val score: Double = 0.0,
    val infoHash: String? = null,
    val studios: Set<String> = emptySet(),
    val hasAnyTextSubs: Boolean = false,
    val hasFullRusSubs: Boolean = false,
    val hasFullEngSubs: Boolean = false,
    val hasDvTag: Boolean = false,
    val hasRemuxTag: Boolean = false
)

data class RankedRelease(
    val release: AnalyzedRelease,
    val note: String
)

data class ReleasePreference(
    val title: String,
    val resolution: Int = 0,
    val isHdr: Boolean = false,
    val isDvOnly: Boolean = false,
    val isDub: Boolean = false,
    val hasRussian: Boolean = false,
    val hasOriginal: Boolean = false,
    val size: Long = 0L,
    val detailsUrl: String? = null,
    val avoidDecodeFormat: Boolean = false
)

data class RankContext(
    val isSerial: Boolean,
    val originalLanguage: String?,
    val runtimeMinutes: Int,
    val seasonEpisodeCounts: Map<Int, Int> = emptyMap(),
    val targetSeason: Int = 0,
    val targetEpisode: Int = 0,
    val maxQuality: Int = 2160,
    val hdrAllowed: Boolean = true,
    val preferDetailsUrl: String? = null,
    val preferTitle: String? = null,
    val skipKeys: Set<String> = emptySet(),
    val sizePreset: TorrentSizePreset = TorrentSizePreset.UNLIMITED,
    val audioPreference: AudioPreference = AudioPreference.RUSSIAN
)

private data class Tier(
    val qualities: List<Int>,
    val subs: SubsReq,
    val audio: AudioReq,
    val note: String,
    val loose: Boolean = false
)

private enum class SubsReq { NONE, ANY, BOTH }
private enum class AudioReq { RUS, RUS_ORIG, DUB_ORIG, ORIG }

/**
 * Faithful Kotlin port of VibeXFilms' vibex_autoplay.js ranking and torrent analysis logic.
 */
object AutoplayRanker {

    const val MAX_ATTEMPTS = 5
    private const val HDR_PENALTY = 8.0

    private val TEXT_SUBS = setOf("subrip", "srt", "ass", "ssa", "webvtt", "text")
    private val NOT_FULL_SUBS = Regex("forced|надпис|форсир|signs|songs", RegexOption.IGNORE_CASE)

    private val BITRATE_BANDS = mapOf(
        2160 to listOf(12.0, 15.0, 30.0, 45.0),
        1080 to listOf(4.0, 7.0, 15.0, 25.0),
        720 to listOf(2.0, 3.0, 6.0, 12.0)
    )

    private val LANG3 = mapOf(
        "en" to "eng", "ru" to "rus", "uk" to "ukr", "be" to "bel", "kk" to "kaz",
        "ja" to "jpn", "ko" to "kor", "zh" to "chi", "cn" to "chi", "fr" to "fre",
        "de" to "ger", "es" to "spa", "it" to "ita", "pt" to "por", "pl" to "pol",
        "tr" to "tur", "hi" to "hin", "sv" to "swe", "da" to "dan", "no" to "nor",
        "fi" to "fin", "nl" to "dut", "cs" to "cze", "hu" to "hun", "th" to "tha",
        "he" to "heb", "ar" to "ara", "id" to "ind", "fa" to "per", "el" to "gre",
        "ro" to "rum", "bg" to "bul", "sr" to "srp", "hr" to "hrv", "ka" to "geo",
        "is" to "ice"
    )

    private val LANG3_ALIAS = mapOf(
        "fra" to "fre", "deu" to "ger", "zho" to "chi", "nld" to "dut",
        "ces" to "cze", "ron" to "rum", "ell" to "gre", "fas" to "per",
        "kat" to "geo", "nob" to "nor", "nno" to "nor", "isl" to "ice"
    )

    private val TECH_WORDS = Regex(
        """^(\d|web|hevc|avc|h\.?26|x26|hdr|sdr|dolby|dv\b|4k|uhd|bd|blu|remux|rip|imax|ukr|eng|sub|ts\b|d\b|p\b|a\b|l\b|дубл|многогол|двухгол|одногол|авторск|проф)""",
        RegexOption.IGNORE_CASE
    )

    private val RE_BRACKET_RANGE = Regex("""\[(\d{1,2})x(\d{1,3})(?:-(\d{1,3}))?(?:\s*из\s*(\d{1,3}))?]""", RegexOption.IGNORE_CASE)
    private val RE_SEASON_EP_RU = Regex("""(\d{1,2})\s*сезон\S*\s*:?\s*(\d{1,3})\s*-\s*(\d{1,3})\s*сер\S*(?:\s*из\s*(\d{1,3}))?""", RegexOption.IGNORE_CASE)
    private val RE_SEASONS_SLASH_EPS = Regex("""Сезоны?\s*:?\s*(\d{1,2})(?:\s*-\s*(\d{1,2}))?\s*/\s*Серии\s*:?\s*(\d{1,3})(?:\s*-\s*(\d{1,3}))?(?:\s*из\s*(\d{1,3}))?""", RegexOption.IGNORE_CASE)
    private val RE_SEASON_SPAN_RU = Regex("""(\d{1,2})\s*-\s*(\d{1,2})\s*сезон""", RegexOption.IGNORE_CASE)
    private val RE_SEASONS_EN_RU = Regex("""(?:Сезоны?|Seasons?)\s*:?\s*(\d{1,2})(?:\s*-\s*(\d{1,2}))?""", RegexOption.IGNORE_CASE)
    private val RE_SEASON_SINGLE_RU = Regex("""(\d{1,2})\s*сезон""", RegexOption.IGNORE_CASE)
    private val RE_SXXEXX = Regex("""\bS(\d{2})(?:E(\d{2,3})(?:-E?(\d{2,3}))?)?(?:\s*-\s*S(\d{2}))?""")

    private val RE_HEVC = Regex("""HEVC|H\.?265|x265""", RegexOption.IGNORE_CASE)
    private val RE_AV1 = Regex("""\bAV1\b""", RegexOption.IGNORE_CASE)
    private val RE_H264 = Regex("""AVC|H\.?264|x264""", RegexOption.IGNORE_CASE)
    private val RE_2160 = Regex("""2160p|\b4K\b|\bUHD\b""", RegexOption.IGNORE_CASE)
    private val RE_1080 = Regex("""1080[pi]""", RegexOption.IGNORE_CASE)
    private val RE_720 = Regex("""720p""", RegexOption.IGNORE_CASE)
    private val RE_SDR = Regex("""\bSDR\b""", RegexOption.IGNORE_CASE)
    private val RE_HDR = Regex("""\bHDR|Dolby\s*Vision|\bDV\b|\bDoVi\b|\bHLG\b""", RegexOption.IGNORE_CASE)
    private val RE_DV_P5 = Regex("""Profile\s*5\b|\bP5\b|Dolby\s*Vision\s*TV""", RegexOption.IGNORE_CASE)
    private val RE_DV_ONLY = Regex("""Dolby\s*Vision|\bDV\b""", RegexOption.IGNORE_CASE)
    private val RE_BAD_CAM = Regex("""\b(CAMRip|CAM|TS|TC|HDTS|HDTC|TeleSync|Telecine|TS-?AVC|TS-?Rip)\b|Звук с TS""", RegexOption.IGNORE_CASE)
    private val RE_LEGACY_SD_RIP = Regex("""\b(WEB-?DLRip|DVDRip|TVRip|SATRip|IPTVRip|HDTVRip|VHSRip)\b""", RegexOption.IGNORE_CASE)
    private val RE_LEGACY_CODEC = Regex("""\b(XviD|DivX|MPEG-?4|MP4V)\b|\.(avi)\b|\bAVI\b""", RegexOption.IGNORE_CASE)
    private val LEGACY_VIDEO_CODECS = setOf("mpeg4", "msmpeg4v3", "msmpeg4v2", "xvid", "divx", "wmv3", "flv1")
    private val RE_BTIH = Regex("""(?:btih:|^)([0-9a-fA-F]{40}|[A-Z2-7]{32})(?:&|$)""", RegexOption.IGNORE_CASE)
    private val RE_DUB_TITLE = Regex("""(^|[^А-Яа-яЁё])(ДБ|[Дд]убляж)([^А-Яа-яЁё]|$)|\bDub\b|\|\s*D\s*(,|\||$)|(^|\s)D,\s*[A-Z]""")
    private val RE_DUB_AUDIO = Regex("""дубл|dub""", RegexOption.IGNORE_CASE)
    private val RE_RUS_TITLE = Regex(
        """ДБ|ПМ|ПД|ЛМ|ЛО|АП|[Дд]убляж|MVO|DVO|AVO|\bRus\b|\|\s*[DPLA]\s*(,|\|)|LostFilm|HDRezka|Red\s*Head\s*Sound|\bRHS\b|Невафильм|TVShows|ColdFilm|Кубик|NewStudio|AlexFilm|Jaskier|Пифагор|Мосфильм|Flarrow|Kerob|RuDub|AniLibria""",
        RegexOption.IGNORE_CASE
    )
    private val RE_ORIG_TITLE = Regex("""\bEng\b|Original|Оригинал""", RegexOption.IGNORE_CASE)
    private val RE_WHITESPACE = Regex("""\s+""")
    private val RE_HDR_OR_SDR = Regex("""HDR|SDR""", RegexOption.IGNORE_CASE)
    private val RE_PREFIX_OT = Regex("""^\s*от\s+""", RegexOption.IGNORE_CASE)
    private val RE_REMUX = Regex("""\bRemux\b""", RegexOption.IGNORE_CASE)
    private val RE_DV_TAG = Regex("""dolby\s*vision|\bdovi\b|\bdv\b""", RegexOption.IGNORE_CASE)

    private data class PreparedRankContext(
        val ctx: RankContext,
        val origLang3: String,
        val skipHashes: Set<String>,
        val preferStudios: Set<String>
    )

    private data class ScoredCandidate(
        val release: AnalyzedRelease,
        val score: Double,
        val bitrateMbps: Double,
        val exceedsSize: Boolean,
        val hasOriginal: Boolean,
        val coverageResult: CoverageResult
    )

    private data class SimilarCandidate(
        val release: AnalyzedRelease,
        val score: Double,
        val coverageRank: Int
    )

    fun extractInfoHash(value: String?): String? {
        if (value.isNullOrBlank()) return null
        val match = RE_BTIH.find(value.trim()) ?: return null
        return match.groupValues[1].lowercase()
    }

    internal fun isSkipped(key: String, skipKeys: Set<String>, skipHashes: Set<String>): Boolean {
        if (key in skipKeys) return true
        if (skipHashes.isEmpty()) return false
        val hash = extractInfoHash(key) ?: return false
        return hash in skipHashes
    }

    internal fun isSkipped(r: AnalyzedRelease, skipKeys: Set<String>, skipHashes: Set<String>): Boolean {
        if (r.key in skipKeys) return true
        if (skipHashes.isEmpty()) return false
        val hash = r.infoHash ?: extractInfoHash(r.key) ?: return false
        return hash in skipHashes
    }

    fun lang3(code: String?): String {
        val c = (code ?: "").trim().lowercase()
        if (c.length == 2) return LANG3[c] ?: c
        return LANG3_ALIAS[c] ?: c
    }

    fun parseCoverage(title: String?): Map<Int, SeasonCoverage>? {
        val text = (title ?: "").replace(RE_WHITESPACE, " ")
        val result = mutableMapOf<Int, SeasonCoverage>()
        var found = false

        fun addRange(season: Int, from: Int = 0, to: Int = 0, total: Int = 0) {
            found = true
            val cur = result[season]
            if (cur is SeasonCoverage.FullSeason) return
            if (from <= 0) {
                result[season] = SeasonCoverage.FullSeason
                return
            }
            val endEp = if (to > 0) to else from
            result[season] = if (cur is SeasonCoverage.Range) {
                SeasonCoverage.Range(
                    from = min(cur.from, from),
                    to = max(cur.to, endEp),
                    total = if (total > 0) total else cur.total
                )
            } else {
                SeasonCoverage.Range(from = from, to = endEp, total = total)
            }
        }

        fun addSeasons(from: Int, to: Int) {
            val end = if (to >= from) to else from
            for (s in from..end) addRange(s)
        }

        RE_BRACKET_RANGE.findAll(text).forEach { m ->
            addRange(
                season = m.groupValues[1].toInt(),
                from = m.groupValues[2].toInt(),
                to = m.groupValues[3].toIntOrNull() ?: m.groupValues[2].toInt(),
                total = m.groupValues[4].toIntOrNull() ?: 0
            )
        }

        RE_SEASON_EP_RU.findAll(text).forEach { m ->
            addRange(
                season = m.groupValues[1].toInt(),
                from = m.groupValues[2].toInt(),
                to = m.groupValues[3].toInt(),
                total = m.groupValues[4].toIntOrNull() ?: 0
            )
        }

        RE_SEASONS_SLASH_EPS.findAll(text).forEach { m ->
            val sFrom = m.groupValues[1].toInt()
            val sTo = m.groupValues[2].toIntOrNull()
            if (sTo != null) {
                addSeasons(sFrom, sTo)
            } else {
                val eFrom = m.groupValues[3].toInt()
                val eTo = m.groupValues[4].toIntOrNull() ?: eFrom
                val total = m.groupValues[5].toIntOrNull() ?: 0
                addRange(sFrom, eFrom, eTo, total)
            }
        }

        if (!found) {
            RE_SEASON_SPAN_RU.findAll(text).forEach { m ->
                addSeasons(m.groupValues[1].toInt(), m.groupValues[2].toInt())
            }
            RE_SEASONS_EN_RU.findAll(text).forEach { m ->
                val sFrom = m.groupValues[1].toInt()
                val sTo = m.groupValues[2].toIntOrNull() ?: sFrom
                addSeasons(sFrom, sTo)
            }
            RE_SEASON_SINGLE_RU.findAll(text).forEach { m ->
                addSeasons(m.groupValues[1].toInt(), m.groupValues[1].toInt())
            }
            RE_SXXEXX.findAll(text).forEach { m ->
                val s = m.groupValues[1].toInt()
                val eFrom = m.groupValues[2].toIntOrNull()
                val eTo = m.groupValues[3].toIntOrNull()
                val sTo = m.groupValues[4].toIntOrNull()
                when {
                    sTo != null -> addSeasons(s, sTo)
                    eFrom != null -> addRange(s, eFrom, eTo ?: eFrom)
                    else -> addSeasons(s, s)
                }
            }
        }

        return if (found) result else null
    }

    fun covers(coverage: Map<Int, SeasonCoverage>?, season: Int, episode: Int): CoverageResult {
        if (coverage == null) return CoverageResult.MAYBE
        return when (val c = coverage[season]) {
            null -> CoverageResult.NO
            is SeasonCoverage.FullSeason -> CoverageResult.YES
            is SeasonCoverage.Range -> if (episode in c.from..c.to) CoverageResult.YES else CoverageResult.NO
        }
    }

    fun fullSeason(coverage: Map<Int, SeasonCoverage>?, season: Int, episodeCounts: Map<Int, Int>): Boolean {
        val c = coverage?.get(season) ?: return false
        if (c is SeasonCoverage.FullSeason) return true
        if (c is SeasonCoverage.Range) {
            val count = episodeCounts[season] ?: 0
            return c.from == 1 && count > 0 && c.to >= count
        }
        return false
    }

    fun packEpisodes(coverage: Map<Int, SeasonCoverage>?, episodeCounts: Map<Int, Int>): Int {
        if (coverage == null) return 0
        return coverage.entries.sumOf { (s, c) ->
            when (c) {
                is SeasonCoverage.FullSeason -> episodeCounts[s] ?: 0
                is SeasonCoverage.Range -> (c.to - c.from + 1).coerceAtLeast(0)
            }
        }
    }

    fun analyze(item: JacRedResult): AnalyzedRelease {
        val title = item.title
        val ff = item.ffprobe?.takeIf { it.isNotEmpty() }
        var codec = ""
        var width = 0
        val audio = mutableListOf<TrackInfo>()
        val subs = mutableListOf<TrackInfo>()

        ff?.forEach { s ->
            val tags = s.tags
            if (s.codecType == "video" && codec.isEmpty() && s.codecName != "mjpeg" && s.codecName != "png") {
                codec = s.codecName.lowercase()
                width = s.width
            }
            if (s.codecType == "audio") {
                audio.add(TrackInfo(lang = lang3(tags?.language), title = tags?.title.orEmpty()))
            }
            if (s.codecType == "subtitle") {
                subs.add(
                    TrackInfo(
                        lang = lang3(tags?.language),
                        title = tags?.title.orEmpty(),
                        isText = s.codecName.lowercase() in TEXT_SUBS
                    )
                )
            }
        }

        if (codec.isEmpty()) {
            codec = when {
                RE_HEVC.containsMatchIn(title) -> "hevc"
                RE_AV1.containsMatchIn(title) -> "av1"
                RE_H264.containsMatchIn(title) -> "h264"
                else -> ""
            }
        }

        val resolution = when {
            width >= 3000 -> 2160
            width >= 1700 -> 1080
            width >= 1200 -> 720
            width > 0 -> 480
            RE_2160.containsMatchIn(title) -> 2160
            RE_1080.containsMatchIn(title) -> 1080
            RE_720.containsMatchIn(title) -> 720
            else -> 0
        }

        val isHdr = !RE_SDR.containsMatchIn(title) && RE_HDR.containsMatchIn(title)
        val isDvOnly = RE_DV_P5.containsMatchIn(title) ||
            (RE_DV_ONLY.containsMatchIn(title) && !RE_HDR_OR_SDR.containsMatchIn(title))
        val isBadCam = RE_BAD_CAM.containsMatchIn(title)
        val isLegacyRip = RE_LEGACY_CODEC.containsMatchIn(title) ||
            codec in LEGACY_VIDEO_CODECS ||
            (RE_LEGACY_SD_RIP.containsMatchIn(title) && resolution < 720)

        val isDub = RE_DUB_TITLE.containsMatchIn(title) ||
            audio.any { it.lang == "rus" && RE_DUB_AUDIO.containsMatchIn(it.title) }

        val rusAudioCount = if (ff != null) {
            audio.count { it.lang == "rus" }
        } else {
            if (RE_RUS_TITLE.containsMatchIn(title)) 1 else 0
        }

        var hasAnyTextSubs = false
        var hasFullRusSubs = false
        var hasFullEngSubs = false
        for (sub in subs) {
            if (sub.isText && !NOT_FULL_SUBS.containsMatchIn(sub.title)) {
                hasAnyTextSubs = true
                if (sub.lang == "rus") hasFullRusSubs = true
                else if (sub.lang == "eng") hasFullEngSubs = true
            }
        }

        val key = item.uniqueKey
        return AnalyzedRelease(
            item = item,
            key = key,
            title = title,
            hasFfprobe = ff != null,
            codec = codec,
            width = width,
            resolution = resolution,
            isHdr = isHdr,
            isDvOnly = isDvOnly,
            isBadCam = isBadCam,
            isLegacyRip = isLegacyRip,
            isDub = isDub,
            rusAudioCount = rusAudioCount,
            audio = audio,
            subs = subs,
            size = item.size,
            seeds = item.seeders,
            coverage = parseCoverage(title),
            infoHash = extractInfoHash(key),
            studios = studios(title).toSet(),
            hasAnyTextSubs = hasAnyTextSubs,
            hasFullRusSubs = hasFullRusSubs,
            hasFullEngSubs = hasFullEngSubs,
            hasDvTag = isDvOnly || RE_DV_TAG.containsMatchIn(title),
            hasRemuxTag = RE_REMUX.containsMatchIn(title)
        )
    }

    private fun hasOriginal(r: AnalyzedRelease, origLang3: String): Boolean {
        if (origLang3 == "rus") return r.rusAudioCount > 0
        if (!r.hasFfprobe) return RE_ORIG_TITLE.containsMatchIn(r.title)
        val known = origLang3.length == 3
        return r.audio.any { a ->
            if (known) a.lang == origLang3 else a.lang.isNotEmpty() && a.lang != "rus" && a.lang != "ukr"
        }
    }

    fun studios(title: String?): List<String> {
        val parts = (title ?: "").split('|').drop(1)
        val list = mutableListOf<String>()
        for (part in parts) {
            for (raw in part.split(',')) {
                val s = raw.replace(RE_PREFIX_OT, "")
                    .trim()
                    .lowercase()
                if (s.length >= 4 && !TECH_WORDS.containsMatchIn(s)) list.add(s)
            }
        }
        return list
    }

    fun sameStudio(a: String?, b: String?): Boolean {
        val sb = studios(b).toSet()
        return studios(a).any { it in sb }
    }

    private fun bitrateMbps(r: AnalyzedRelease, ctx: RankContext): Double {
        val minutes = if (ctx.isSerial) {
            packEpisodes(r.coverage, ctx.seasonEpisodeCounts) * ctx.runtimeMinutes
        } else {
            ctx.runtimeMinutes
        }
        if (minutes <= 0 || r.size <= 0L) return 0.0
        return r.size * 8.0 / (minutes * 60.0) / 1_000_000.0
    }

    private fun tiersFor(ctx: RankContext): List<Tier> {
        val quality = listOf(2160, 1080).filter { it <= ctx.maxQuality }
        val russian = lang3(ctx.originalLanguage) == "rus"
        val audio = if (ctx.isSerial) AudioReq.RUS else AudioReq.DUB_ORIG
        val tiers = mutableListOf<Tier>()

        fun add(subs: SubsReq, audioReq: AudioReq, note: String) {
            quality.forEach { q ->
                tiers.add(Tier(qualities = listOf(q), subs = subs, audio = audioReq, note = note))
            }
        }

        if (russian) {
            add(SubsReq.NONE, AudioReq.RUS, "")
        } else if (ctx.audioPreference == AudioPreference.ORIGINAL) {
            add(SubsReq.ANY, AudioReq.ORIG, "")
            add(SubsReq.NONE, AudioReq.ORIG, "Не нашлось раздачи с субтитрами")
        } else {
            add(SubsReq.BOTH, audio, "")
            add(SubsReq.ANY, audio, "Не нашлось раздачи с русскими и английскими субтитрами")
            if (!ctx.isSerial) add(SubsReq.ANY, AudioReq.RUS_ORIG, "Не нашлось раздачи с дубляжом")
        }

        val looseAudio = if (!russian && ctx.audioPreference == AudioPreference.ORIGINAL) {
            AudioReq.ORIG
        } else {
            AudioReq.RUS
        }
        tiers.add(
            Tier(
                qualities = listOf(2160, 1080, 720).filter { it <= ctx.maxQuality },
                subs = SubsReq.NONE,
                audio = looseAudio,
                note = "Подходящих раздач мало, выбрана лучшая из доступных",
                loose = true
            )
        )
        return tiers
    }

    private fun exceedsSizePreset(r: AnalyzedRelease, ctx: RankContext): Boolean {
        if (ctx.sizePreset == TorrentSizePreset.UNLIMITED) return false
        return if (!ctx.isSerial && r.size > 0L) {
            (r.size.toDouble() / 1_073_741_824.0) > ctx.sizePreset.maxMovieGb
        } else if (ctx.isSerial) {
            val mbps = bitrateMbps(r, ctx)
            mbps > 0.0 && mbps > ctx.sizePreset.maxBitrateMbps
        } else {
            false
        }
    }

    private fun passes(c: ScoredCandidate, tier: Tier, ctx: RankContext): Boolean {
        val r = c.release
        // CAM/TS/TC releases are NEVER allowed; Dolby Vision IS allowed
        if (r.isBadCam) return false
        if (r.resolution !in tier.qualities) return false
        if (r.codec.isNotEmpty()) {
            if (r.codec != "hevc" && r.codec != "h264" && !(tier.loose && r.codec == "av1")) return false
        } else if (!tier.loose) {
            return false
        }
        if (!r.hasFfprobe && !tier.loose) return false
        val minSeeds = if (tier.loose) 1 else when (r.resolution) {
            2160 -> 5
            1080 -> 3
            else -> 2
        }
        if (r.seeds < minSeeds) return false

        when (tier.audio) {
            AudioReq.DUB_ORIG -> if (!(r.isDub && r.rusAudioCount > 0 && c.hasOriginal)) return false
            AudioReq.RUS_ORIG -> if (!(r.rusAudioCount > 0 && c.hasOriginal)) return false
            AudioReq.RUS -> if (r.rusAudioCount <= 0) return false
            AudioReq.ORIG -> if (!c.hasOriginal) return false
        }

        when (tier.subs) {
            SubsReq.BOTH -> if (!(r.hasFullRusSubs && r.hasFullEngSubs)) return false
            SubsReq.ANY -> if (!r.hasAnyTextSubs) return false
            SubsReq.NONE -> Unit
        }

        if (!tier.loose && c.exceedsSize) return false

        // Only guard against absurdly low bitrates; never cap high-bitrate 4K BDRemux!
        val band = BITRATE_BANDS[r.resolution] ?: BITRATE_BANDS[1080]!!
        if (!tier.loose && c.bitrateMbps > 0.0 && c.bitrateMbps < band[0]) return false

        if (ctx.isSerial && c.coverageResult == CoverageResult.NO) return false

        return true
    }

    private fun scoreCandidate(
        r: AnalyzedRelease,
        prepared: PreparedRankContext,
        mbps: Double,
        exceedsSize: Boolean,
        hasOrig: Boolean,
        covResult: CoverageResult
    ): Double {
        val ctx = prepared.ctx
        var value = ln((r.seeds + 1).toDouble()) / ln(10.0) * 10.0
        val isRemux = mbps >= 35.0 || r.hasRemuxTag

        // Strong maximum-quality preference (including 4K BDRemux when enough seeders)
        value += when (r.resolution) {
            2160 -> 18.0
            1080 -> 10.0
            720 -> 4.0
            else -> 0.0
        }
        if (r.resolution == 2160 && isRemux && ctx.sizePreset == TorrentSizePreset.UNLIMITED) {
            value += when {
                r.seeds >= 10 -> 6.0
                r.seeds >= 5 -> 0.0
                else -> -10.0
            }
        }

        if (exceedsSize) value -= 30.0

        if (ctx.audioPreference == AudioPreference.ORIGINAL) {
            if (hasOrig) value += 14.0
            if (r.rusAudioCount > 0) value += 2.0
        } else {
            if (r.rusAudioCount > 0) value += 8.0
            if (r.isDub) value += 5.0
            if (hasOrig) value += 3.0
        }
        if (r.hasAnyTextSubs) value += 3.0
        if (!r.hasFfprobe) value -= 2.0
        if (r.isLegacyRip) value -= 22.0 else if (r.resolution == 480) value -= 12.0
        if (r.isHdr && !ctx.hdrAllowed) value -= HDR_PENALTY
        if (r.isHdr && ctx.hdrAllowed) value += 3.0

        if (ctx.isSerial) {
            val voices = r.rusAudioCount + if (hasOrig) 1 else 0
            value += ln(max(1, voices).toDouble()) / ln(2.0) * 3.0
            if (covResult == CoverageResult.MAYBE) value -= 6.0
            if (fullSeason(r.coverage, ctx.targetSeason, ctx.seasonEpisodeCounts)) value += 4.0
        }

        if (!ctx.preferDetailsUrl.isNullOrBlank() && r.item.details == ctx.preferDetailsUrl) {
            value += 100.0
        } else if (prepared.preferStudios.isNotEmpty() && r.studios.any { it in prepared.preferStudios }) {
            value += 8.0
        }

        return value
    }

    fun matchesSettings(r: AnalyzedRelease, maxQuality: Int, hdrAllowed: Boolean): Boolean {
        if (r.isBadCam) return false
        if (r.resolution > 0 && r.resolution > maxQuality) return false
        if (!hdrAllowed && (r.isHdr || r.isDvOnly)) return false
        return true
    }

    fun rank(results: List<JacRedResult>, ctx: RankContext, limit: Int = MAX_ATTEMPTS): List<RankedRelease> =
        rankAnalyzed(results.map(::analyze), ctx, limit)

    fun preferenceFrom(item: JacRedResult, originalLanguage: String? = null): ReleasePreference {
        val a = analyze(item)
        val probeCtx = RankContext(
            isSerial = false,
            originalLanguage = originalLanguage,
            runtimeMinutes = 0
        )
        return ReleasePreference(
            title = a.title,
            resolution = a.resolution,
            isHdr = a.isHdr,
            isDvOnly = a.isDvOnly,
            isDub = a.isDub,
            hasRussian = a.rusAudioCount > 0,
            hasOriginal = hasOriginal(a, lang3(probeCtx.originalLanguage)),
            size = a.size,
            detailsUrl = item.details
        )
    }

    fun preferenceFromTitle(
        title: String,
        detailsUrl: String? = null,
        size: Long = 0L,
        originalLanguage: String? = null,
        avoidDecodeFormat: Boolean = false
    ): ReleasePreference = preferenceFrom(
        JacRedResult(
            title = title,
            details = detailsUrl.orEmpty(),
            sizeRaw = size.toDouble()
        ),
        originalLanguage = originalLanguage
    ).copy(avoidDecodeFormat = avoidDecodeFormat)

    private fun coverageRank(isSerial: Boolean, cov: CoverageResult): Int =
        if (!isSerial) 2 else when (cov) {
            CoverageResult.YES -> 2
            CoverageResult.MAYBE -> 1
            CoverageResult.NO -> 0
        }

    fun rankSimilar(
        analyzedReleases: List<AnalyzedRelease>,
        reference: ReleasePreference,
        ctx: RankContext,
        limit: Int = 4
    ): List<RankedRelease> {
        val skipHashes = ctx.skipKeys.mapNotNull(::extractInfoHash).toSet()
        val origLang3 = lang3(ctx.originalLanguage)
        val refStudios = studios(reference.title).toSet()
        val scored = ArrayList<SimilarCandidate>(analyzedReleases.size)

        for (r in analyzedReleases) {
            if (!matchesSettings(r, ctx.maxQuality, ctx.hdrAllowed)) continue
            if (isSkipped(r, ctx.skipKeys, skipHashes)) continue
            val cov = if (ctx.isSerial) covers(r.coverage, ctx.targetSeason, ctx.targetEpisode) else CoverageResult.YES
            if (ctx.isSerial && cov == CoverageResult.NO) continue

            var s = 0.0
            if (refStudios.isNotEmpty() && r.studios.any { it in refStudios }) s += 35.0
            if (!reference.detailsUrl.isNullOrBlank() && r.item.details == reference.detailsUrl) s += 20.0

            if (reference.resolution > 0 && r.resolution > 0) {
                val diff = kotlin.math.abs(r.resolution - reference.resolution)
                if (diff == 0) s += 25.0
                else if (diff <= 1080) s += 10.0
            }

            if (reference.isDub && r.isDub) s += 15.0
            if (reference.hasRussian && r.rusAudioCount > 0) s += 12.0
            if (reference.hasOriginal && hasOriginal(r, origLang3)) {
                s += if (!reference.hasRussian) 15.0 else 12.0
            }

            if (reference.avoidDecodeFormat && reference.isDvOnly && r.isDvOnly) {
                s -= 20.0
            } else if (r.isHdr == reference.isHdr) {
                s += 12.0
            }

            if (reference.size > 0L && r.size > 0L) {
                val ratio = r.size.toDouble() / reference.size.toDouble()
                if (ratio in 0.5..2.0) s += 8.0
                else if (ratio in 0.25..4.0) s += 3.0
            }

            if (ctx.isSerial && cov == CoverageResult.YES) {
                s += 14.0
            }

            s += ln((r.seeds + 1).toDouble()) / ln(10.0) * 10.0
            if (r.seeds == 0) s -= 30.0
            if (r.isLegacyRip) s -= if (reference.avoidDecodeFormat) 40.0 else 25.0
            if (r.hasFfprobe) s += 3.0

            scored.add(
                SimilarCandidate(
                    release = r,
                    score = s,
                    coverageRank = coverageRank(ctx.isSerial, cov)
                )
            )
        }

        return scored
            .sortedWith(
                compareByDescending<SimilarCandidate> { it.release.seeds > 0 }
                    .thenByDescending { it.coverageRank }
                    .thenByDescending { it.score }
                    .thenByDescending { it.release.seeds }
            )
            .take(limit)
            .map { RankedRelease(release = it.release.copy(score = it.score), note = "Запущена похожая раздача") }
    }

    fun rankAnalyzed(
        analyzedReleases: List<AnalyzedRelease>,
        ctx: RankContext,
        limit: Int = MAX_ATTEMPTS
    ): List<RankedRelease> {
        val skipHashes = ctx.skipKeys.mapNotNull(::extractInfoHash).toSet()
        val prepared = PreparedRankContext(
            ctx = ctx,
            origLang3 = lang3(ctx.originalLanguage),
            skipHashes = skipHashes,
            preferStudios = if (!ctx.preferTitle.isNullOrBlank()) studios(ctx.preferTitle).toSet() else emptySet()
        )

        val candidates = ArrayList<ScoredCandidate>(analyzedReleases.size)
        for (r in analyzedReleases) {
            if (!matchesSettings(r, ctx.maxQuality, ctx.hdrAllowed)) continue
            if (isSkipped(r, ctx.skipKeys, skipHashes)) continue
            val mbps = bitrateMbps(r, ctx)
            val exceedsSize = if (ctx.sizePreset == TorrentSizePreset.UNLIMITED) {
                false
            } else if (!ctx.isSerial && r.size > 0L) {
                (r.size.toDouble() / 1_073_741_824.0) > ctx.sizePreset.maxMovieGb
            } else if (ctx.isSerial) {
                mbps > 0.0 && mbps > ctx.sizePreset.maxBitrateMbps
            } else {
                false
            }
            val hasOrig = hasOriginal(r, prepared.origLang3)
            val cov = if (ctx.isSerial) covers(r.coverage, ctx.targetSeason, ctx.targetEpisode) else CoverageResult.YES
            val s = scoreCandidate(r, prepared, mbps, exceedsSize, hasOrig, cov)
            candidates.add(
                ScoredCandidate(
                    release = r,
                    score = s,
                    bitrateMbps = mbps,
                    exceedsSize = exceedsSize,
                    hasOriginal = hasOrig,
                    coverageResult = cov
                )
            )
        }

        // Single sort reused across all tiers
        candidates.sortWith(
            compareByDescending<ScoredCandidate> { it.score }
                .thenByDescending { it.release.size }
        )

        val picked = mutableListOf<RankedRelease>()
        val used = mutableSetOf<String>()

        for (tier in tiersFor(ctx)) {
            if (picked.size >= limit) break
            for (c in candidates) {
                if (picked.size >= limit) break
                if (c.release.key !in used && passes(c, tier, ctx)) {
                    used.add(c.release.key)
                    picked.add(RankedRelease(release = c.release.copy(score = c.score), note = tier.note))
                }
            }
        }

        // Tier 4: Guaranteed best available non-CAM fallback (never returns empty if any non-CAM release exists)
        if (picked.size < limit) {
            val fallback = candidates
                .filter { it.release.key !in used }
                .sortedWith(
                    compareByDescending<ScoredCandidate> { coverageRank(ctx.isSerial, it.coverageResult) }
                        .thenByDescending { if (it.release.isLegacyRip) 0 else 1 }
                        .thenByDescending {
                            if (ctx.audioPreference == AudioPreference.ORIGINAL) {
                                if (it.hasOriginal) 1 else 0
                            } else {
                                if (it.release.rusAudioCount > 0) 1 else 0
                            }
                        }
                        .thenByDescending { it.score }
                )
            for (c in fallback) {
                if (picked.size >= limit) break
                used.add(c.release.key)
                picked.add(RankedRelease(release = c.release.copy(score = c.score), note = "Автовыбор: лучшая доступная раздача"))
            }
        }

        return picked
    }
}
