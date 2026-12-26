package com.vibex.vibes.domain.autoplay

import com.vibex.vibes.torrserver.TorrentFileStat

data class ParsedEpisode(
    val season: Int,
    val episode: Int
)

data class MovieFileMatch(
    val file: TorrentFileStat,
    val confident: Boolean
)

object EpisodeFileMatcher {

    val VIDEO_EXTENSIONS = setOf(
        "asf", "wmv", "divx", "avi", "mp4", "m4v", "mov", "3gp", "3g2",
        "mkv", "trp", "tp", "mts", "mpg", "mpeg", "dat", "vob", "rm",
        "rmvb", "m2ts", "ts"
    )
    private val DISC_EXTENSIONS = setOf("vob", "m2ts")
    val SUBTITLE_EXTENSIONS = setOf("srt", "ass", "ssa", "vtt", "sub", "smi", "sbv")

    private val RE_DISC_PATH = Regex("""(^|/)(BDMV|VIDEO_TS)/""", RegexOption.IGNORE_CASE)
    private val RE_MOVIE_JUNK = Regex(
        """(^|[^\p{L}\p{N}])(sample|trailer|teaser|bonus|extras?|featurette|making[.\s_-]+of|behind[.\s_-]+the[.\s_-]+scenes|deleted[.\s_-]+scenes?|interview|outtakes|gag[.\s_-]+reel|promo|трейлер|тизер|бонус|доп[.\s_-]*материал\p{L}*|фильм[.\s_-]+о[.\s_-]+фильме|вырезанн\p{L}*)([^\p{L}\p{N}]|$)""",
        RegexOption.IGNORE_CASE
    )
    private val RE_TECH_NOISE = Regex(
        """(^|[^\p{L}\p{N}])(2160p|1080[pi]|720p|480p|576p|4k|uhd|hdr10\+?|hdr|dovi|dv|sdr|hevc|avc|x264|x265|h\.?264|h\.?265|10bit|8bit|web-?dl|webrip|bdrip|bdremux|remux|blu-?ray|dvdrip|hdtv|ddp\s*5\.1|dd\s*5\.1|dts-?hd|dts|e?ac-?3|aac|flac|truehd|atmos|5\.1|7\.1|2\.0|rus|eng|ukr|sub|dub|mvo|dvo|avo|imax|extended|theatrical|director'?s|director|cut|unrated|remastered|open[.\s_-]+matte|режисс[её]рск\p{L}*|театральн\p{L}*|расширенн\p{L}*|полн\p{L}*|верси\p{L}*|издани\p{L}*)([^\p{L}\p{N}]|$)""",
        RegexOption.IGNORE_CASE
    )
    private val RE_YEAR = Regex("""(?<!\d)(19\d{2}|20\d{2})(?!\d)""")
    private val RE_LEADING_COLLECTION_INDEX = Regex("""^\s*(\d{1,2})[.\s)_-]+(?=\D)""")
    private val RE_PART_WORD_ARABIC = Regex(
        """(?:part|pt|vol|часть|ч\.?)\s*(\d{1,2})(?!\d)""",
        RegexOption.IGNORE_CASE
    )
    private val RE_PART_ARABIC = Regex(
        """(?<![\d.])(\d{1,2})(?![\d.])(?!\s*(?:p|i|bit|gb|mb|kb|fps|hz|ch|x|мин|min)\b)""",
        RegexOption.IGNORE_CASE
    )
    private val RE_PART_ROMAN_MULTI = Regex(
        """(^|[^\p{L}\p{N}])(IX|IV|VIII|VII|VI|III|II|X|V)([^\p{L}\p{N}]|$)"""
    )
    private val RE_PART_ROMAN_ONE = Regex(
        """[\p{L}\p{N}]+[\s:_-]+I(?=[\s:._,\-–—()\]]|$)"""
    )
    private val RE_WORD_SPLIT = Regex("""[^\p{L}\p{N}]+""")
    private val TITLE_STOP_WORDS = setOf(
        "the", "of", "and", "in", "to", "a", "an", "for", "on", "at", "by", "from",
        "и", "в", "на", "с", "из", "к", "по", "для", "о", "об", "от", "у", "за"
    )
    private val RE_SXXEXX = Regex("""[Ss](\d{1,2})[.\s_-]*[Ee](\d{1,3})\b""")
    private val RE_XX_X_XX = Regex("""\b(\d{1,2})x(\d{1,3})\b""", RegexOption.IGNORE_CASE)
    private val RE_SEASON_FOLDER = Regex("""(?:season|сезон|s)[.\s_-]*(\d{1,2})\b""", RegexOption.IGNORE_CASE)
    private val RE_EP_RU = Regex("""(\d{1,3})\s*(?:серия|сер\.?|ep\.?|episode)""", RegexOption.IGNORE_CASE)
    private val RE_EP_PREFIX = Regex("""(?:ep|episode|e|серия)[.\s_-]*(\d{1,3})\b""", RegexOption.IGNORE_CASE)
    private val RE_LEADING_NUM = Regex("""^\s*(\d{1,3})(?:[.\s_-]|$)""")
    private val RE_DIGITS = Regex("\\d+")
    private val RE_WHITESPACE = Regex("""\s+""")
    private val RE_SUB_RUS = Regex("""(^|[^a-z])(rus|russian|ru)([^a-z]|$)|рус""")
    private val RE_SUB_ENG = Regex("""(^|[^a-z])(eng|english|en)([^a-z]|$)|англ""")
    private val RE_SUB_UKR = Regex("""(^|[^a-z])(ukr|ukrainian|uk)([^a-z]|$)|укр""")

    /**
     * Pre-indexed subtitle lookup built in O(F) so playlist generation matches
     * all episodes in O(E + F) instead of rescanning every file per episode.
     */
    class ExternalSubtitleIndex internal constructor(
        private val byEpisode: Map<ParsedEpisode, List<TorrentFileStat>>,
        private val unparsed: List<Pair<TorrentFileStat, String>>
    ) {
        fun matchForEpisode(
            targetVideo: TorrentFileStat,
            season: Int,
            episode: Int
        ): List<TorrentFileStat> {
            if (byEpisode.isEmpty() && unparsed.isEmpty()) return emptyList()
            val targetBase = baseName(targetVideo.path).lowercase()
            val epMatches = byEpisode[ParsedEpisode(season, episode)].orEmpty()
            if (unparsed.isEmpty()) return epMatches
            val result = ArrayList<TorrentFileStat>(epMatches.size + unparsed.size)
            val seenIds = HashSet<Int>(epMatches.size + unparsed.size)
            for (sf in epMatches) {
                if (seenIds.add(sf.id)) result.add(sf)
            }
            for ((sf, lowerName) in unparsed) {
                if (lowerName.contains(targetBase) && seenIds.add(sf.id)) {
                    result.add(sf)
                }
            }
            return result
        }
    }

    fun fileExt(path: String): String =
        path.substringAfterLast('.', "").lowercase()

    fun fileName(path: String): String =
        path.substringAfterLast('/').substringAfterLast('\\')

    fun baseName(path: String): String =
        fileName(path).substringBeforeLast('.')

    fun naturalKey(path: String): String =
        RE_DIGITS.replace(path) { m ->
            if (m.value.length > 3) m.value else m.value.padStart(4, '0')
        }

    fun videoFiles(files: List<TorrentFileStat>): List<TorrentFileStat> =
        files
            .filter { fileExt(it.path) in VIDEO_EXTENSIONS }
            .map { it to naturalKey(it.path).lowercase() }
            .sortedBy { it.second }
            .map { it.first }

    fun selectMainMovieFile(files: List<TorrentFileStat>): TorrentFileStat? {
        val main = videoFiles(files).maxByOrNull { it.length } ?: return null
        if (fileExt(main.path) in DISC_EXTENSIONS) return null
        if (RE_DISC_PATH.containsMatchIn(main.path.replace('\\', '/'))) return null
        return main
    }

    fun selectMovieFileForDetails(
        files: List<TorrentFileStat>,
        title: String,
        originalTitle: String = "",
        year: String = ""
    ): MovieFileMatch? {
        val allVideos = videoFiles(files)
        if (allVideos.isEmpty()) return null

        val nonJunk = allVideos.filterNot {
            RE_MOVIE_JUNK.containsMatchIn(it.path.replace('\\', '/'))
        }.ifEmpty { allVideos }

        if (nonJunk.size == 1) {
            return MovieFileMatch(nonJunk.first(), confident = true)
        }

        val allDisc = nonJunk.all {
            fileExt(it.path) in DISC_EXTENSIONS || RE_DISC_PATH.containsMatchIn(it.path.replace('\\', '/'))
        }
        if (allDisc) {
            return MovieFileMatch(nonJunk.maxBy { it.length }, confident = true)
        }

        val maxLen = nonJunk.maxOf { it.length }
        val candidates = if (maxLen > 0L) {
            nonJunk.filter { it.length >= (maxLen * 0.25).toLong() }.ifEmpty { nonJunk }
        } else {
            nonJunk
        }
        if (candidates.size == 1) {
            return MovieFileMatch(candidates.first(), confident = true)
        }

        val targetYear = year.trim().toIntOrNull()?.takeIf { it in 1900..2099 }
            ?: RE_YEAR.find(title)?.groupValues?.get(1)?.toIntOrNull()
        val targetPart = extractPartNumber(title) ?: extractPartNumber(originalTitle)
        val ruWords = extractTitleWords(title)
        val enWords = extractTitleWords(originalTitle)
        val allTargetWords = ruWords + enWords

        data class ScoredCandidate(
            val file: TorrentFileStat,
            val score: Double,
            val yearConflict: Boolean,
            val partConflict: Boolean
        )

        val scored = candidates.map { file ->
            val normalized = file.path.replace('\\', '/')
            val segments = normalized.split('/').filter { it.isNotBlank() }
            val rawBase = baseName(normalized)
            val rawLastTwo = buildString {
                if (segments.size >= 2) {
                    append(segments[segments.size - 2])
                    append(' ')
                }
                append(rawBase)
            }
            val cleanedName = cleanMovieText(rawBase)
            val cleanedLastTwo = cleanMovieText(rawLastTwo)
            val leadingIndex = extractLeadingCollectionIndex(rawBase)
            val baseWithoutLeading = rawBase.replace(RE_LEADING_COLLECTION_INDEX, "")
            val cleanedWithoutLeading = cleanMovieText(baseWithoutLeading)

            var score = 0.0
            var yearConflict = false
            var partConflict = false

            // 1. Year signal (strongest)
            val fileYears = RE_YEAR.findAll(rawLastTwo)
                .mapNotNull { it.groupValues[1].toIntOrNull() }
                .filter { it != 2160 && it != 1080 }
                .toList()
            if (targetYear != null && fileYears.isNotEmpty()) {
                when {
                    targetYear in fileYears -> score += 50.0
                    fileYears.any { kotlin.math.abs(it - targetYear) == 1 } -> score += 20.0
                    else -> {
                        score -= 60.0
                        yearConflict = true
                    }
                }
            }

            // 2. Part / sequel number signal
            val explicitPart = extractPartNumber(cleanedWithoutLeading)
            if (targetPart != null) {
                when {
                    explicitPart == targetPart -> score += 45.0
                    explicitPart != null && explicitPart != targetPart -> {
                        score -= 55.0
                        partConflict = true
                    }
                    leadingIndex == targetPart -> score += 25.0
                    targetPart > 1 && explicitPart == null -> score -= 20.0
                }
            } else {
                when {
                    explicitPart != null && explicitPart >= 2 -> {
                        score -= 50.0
                        partConflict = true
                    }
                    explicitPart == 1 || leadingIndex == 1 -> score += 20.0
                    else -> score += 10.0
                }
            }

            // 3. Distinctive title word overlap (RU and EN)
            val candidateWords = extractTitleWords(cleanedLastTwo)
            if (candidateWords.isNotEmpty() && allTargetWords.isNotEmpty()) {
                val ruOverlap = if (ruWords.isNotEmpty()) {
                    val matched = ruWords.count { it in candidateWords }
                    if (matched > 0) matched.toDouble() / ruWords.size.toDouble() else 0.0
                } else 0.0
                val enOverlap = if (enWords.isNotEmpty()) {
                    val matched = enWords.count { it in candidateWords }
                    if (matched > 0) matched.toDouble() / enWords.size.toDouble() else 0.0
                } else 0.0
                val bestRecall = maxOf(ruOverlap, enOverlap)
                if (bestRecall > 0.0) {
                    val extraDistinctive = candidateWords.count { it !in allTargetWords }.coerceAtMost(4)
                    score += bestRecall * 40.0 - extraDistinctive * 5.0
                }
            }

            ScoredCandidate(
                file = file,
                score = score,
                yearConflict = yearConflict,
                partConflict = partConflict
            )
        }

        val bestScore = scored.maxOf { it.score }
        // Tie-breaker: within 5 points (e.g. Theatrical vs Director's Cut), choose largest file
        val winner = scored
            .filter { bestScore - it.score <= 5.0 }
            .maxBy { it.file.length }

        val confident = !(
            (winner.yearConflict && winner.partConflict) ||
                (winner.yearConflict && bestScore < 0.0) ||
                (winner.partConflict && bestScore < 0.0)
            )
        return MovieFileMatch(winner.file, confident = confident)
    }

    private fun cleanMovieText(raw: String): String {
        var s = raw.replace('_', ' ').replace('.', ' ')
        repeat(2) {
            s = RE_TECH_NOISE.replace(s, " ")
        }
        return RE_WHITESPACE.replace(s, " ").trim()
    }

    private fun extractLeadingCollectionIndex(fileBaseName: String): Int? =
        RE_LEADING_COLLECTION_INDEX.find(fileBaseName)?.groupValues?.get(1)?.toIntOrNull()
            ?.takeIf { it in 1..20 }

    internal fun extractPartNumber(text: String): Int? {
        if (text.isBlank()) return null
        val noYears = RE_YEAR.replace(text, " ")
        val normalized = noYears.replace('_', ' ').replace('.', ' ')

        RE_PART_WORD_ARABIC.find(normalized)?.groupValues?.get(1)?.toIntOrNull()
            ?.takeIf { it in 1..15 }
            ?.let { return it }

        RE_PART_ROMAN_MULTI.find(normalized)?.groupValues?.get(2)
            ?.let(::romanToInt)
            ?.let { return it }

        if (RE_PART_ROMAN_ONE.containsMatchIn(normalized)) {
            return 1
        }

        // Arabic sequel number (prefer the last match like "Spider-Man 2" or "Dune Part 2", skipping 4-digit years)
        val arabic = RE_PART_ARABIC.findAll(normalized)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .filter { it in 1..15 }
            .toList()
        return arabic.lastOrNull()
    }

    private fun romanToInt(roman: String): Int? = when (roman) {
        "I" -> 1
        "II" -> 2
        "III" -> 3
        "IV" -> 4
        "V" -> 5
        "VI" -> 6
        "VII" -> 7
        "VIII" -> 8
        "IX" -> 9
        "X" -> 10
        else -> null
    }

    private fun extractTitleWords(text: String): Set<String> {
        if (text.isBlank()) return emptySet()
        val noYears = RE_YEAR.replace(text, " ")
        return RE_WORD_SPLIT.split(noYears.lowercase())
            .filter { token ->
                token.length >= 2 &&
                    token !in TITLE_STOP_WORDS &&
                    !token.all { it.isDigit() }
            }
            .toSet()
    }

    fun parseEpisodeFromPath(path: String, fallbackSeason: Int = 1): ParsedEpisode? {
        val normalized = path.replace('\\', '/')
        val name = fileName(normalized)

        RE_SXXEXX.find(name)?.let {
            return ParsedEpisode(it.groupValues[1].toInt(), it.groupValues[2].toInt())
        }
        RE_XX_X_XX.find(name)?.let {
            return ParsedEpisode(it.groupValues[1].toInt(), it.groupValues[2].toInt())
        }

        val folderSeason = normalized.split('/').dropLast(1)
            .firstNotNullOfOrNull { RE_SEASON_FOLDER.find(it)?.groupValues?.get(1)?.toIntOrNull() }
            ?: fallbackSeason

        RE_EP_RU.find(name)?.let {
            return ParsedEpisode(folderSeason, it.groupValues[1].toInt())
        }
        RE_EP_PREFIX.find(name)?.let {
            val ep = it.groupValues[1].toInt()
            if (ep in 1..500) return ParsedEpisode(folderSeason, ep)
        }
        RE_LEADING_NUM.find(name)?.let {
            val ep = it.groupValues[1].toInt()
            if (ep in 1..500) return ParsedEpisode(folderSeason, ep)
        }
        return null
    }

    fun selectEpisodeFile(files: List<TorrentFileStat>, season: Int, episode: Int): TorrentFileStat? {
        val videos = videoFiles(files)
        if (videos.isEmpty()) return null
        var episodeOnlyFallback: TorrentFileStat? = null
        for (f in videos) {
            val parsed = parseEpisodeFromPath(f.path, fallbackSeason = season) ?: continue
            if (parsed.episode == episode) {
                if (parsed.season == season) return f
                if (episodeOnlyFallback == null) episodeOnlyFallback = f
            }
        }
        return episodeOnlyFallback
    }

    fun buildSubtitleIndex(
        files: List<TorrentFileStat>,
        fallbackSeason: Int = 1
    ): ExternalSubtitleIndex {
        val byEpisode = HashMap<ParsedEpisode, MutableList<TorrentFileStat>>()
        val unparsed = ArrayList<Pair<TorrentFileStat, String>>()
        for (f in files) {
            if (fileExt(f.path) !in SUBTITLE_EXTENSIONS) continue
            val parsed = parseEpisodeFromPath(f.path, fallbackSeason = fallbackSeason)
            if (parsed != null) {
                byEpisode.getOrPut(parsed) { ArrayList(2) }.add(f)
            } else {
                unparsed.add(f to fileName(f.path).lowercase())
            }
        }
        return ExternalSubtitleIndex(byEpisode, unparsed)
    }

    fun findExternalSubtitles(
        files: List<TorrentFileStat>,
        targetVideo: TorrentFileStat,
        isSerial: Boolean,
        targetSeason: Int = 0,
        targetEpisode: Int = 0
    ): List<TorrentFileStat> {
        val targetBase = baseName(targetVideo.path).lowercase()
        return files.filter { f ->
            if (fileExt(f.path) !in SUBTITLE_EXTENSIONS) return@filter false
            val name = fileName(f.path).lowercase()
            if (!isSerial || name.contains(targetBase)) return@filter true
            val parsed = parseEpisodeFromPath(f.path, fallbackSeason = targetSeason)
            parsed?.season == targetSeason && parsed.episode == targetEpisode
        }
    }

    fun subtitleLabel(path: String): String {
        val lower = path.lowercase()
        return when {
            RE_SUB_RUS.containsMatchIn(lower) -> "Русские"
            RE_SUB_ENG.containsMatchIn(lower) -> "English"
            RE_SUB_UKR.containsMatchIn(lower) -> "Українські"
            else -> fileName(path)
        }
    }
}
