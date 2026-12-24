package com.vibex.vibes.domain.autoplay

import com.vibex.vibes.torrserver.TorrentFileStat

data class ParsedEpisode(
    val season: Int,
    val episode: Int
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
    private val RE_SXXEXX = Regex("""[Ss](\d{1,2})[.\s_-]*[Ee](\d{1,3})\b""")
    private val RE_XX_X_XX = Regex("""\b(\d{1,2})x(\d{1,3})\b""", RegexOption.IGNORE_CASE)
    private val RE_SEASON_FOLDER = Regex("""(?:season|сезон|s)[.\s_-]*(\d{1,2})\b""", RegexOption.IGNORE_CASE)
    private val RE_EP_RU = Regex("""(\d{1,3})\s*(?:серия|сер\.?|ep\.?|episode)""", RegexOption.IGNORE_CASE)
    private val RE_EP_PREFIX = Regex("""(?:ep|episode|e|серия)[.\s_-]*(\d{1,3})\b""", RegexOption.IGNORE_CASE)
    private val RE_LEADING_NUM = Regex("""^\s*(\d{1,3})(?:[.\s_-]|$)""")

    fun fileExt(path: String): String =
        path.substringAfterLast('.', "").lowercase()

    fun fileName(path: String): String =
        path.substringAfterLast('/').substringAfterLast('\\')

    fun baseName(path: String): String =
        fileName(path).substringBeforeLast('.')

    fun naturalKey(path: String): String =
        Regex("\\d+").replace(path) { m ->
            if (m.value.length > 3) m.value else m.value.padStart(4, '0')
        }

    fun videoFiles(files: List<TorrentFileStat>): List<TorrentFileStat> =
        files
            .filter { fileExt(it.path) in VIDEO_EXTENSIONS }
            .sortedBy { naturalKey(it.path).lowercase() }

    fun selectMainMovieFile(files: List<TorrentFileStat>): TorrentFileStat? {
        val main = videoFiles(files).maxByOrNull { it.length } ?: return null
        if (fileExt(main.path) in DISC_EXTENSIONS) return null
        if (RE_DISC_PATH.containsMatchIn(main.path.replace('\\', '/'))) return null
        return main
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
        videos.firstOrNull { f ->
            val parsed = parseEpisodeFromPath(f.path, fallbackSeason = season)
            parsed?.season == season && parsed.episode == episode
        }?.let { return it }

        // Fallback: if single-season pack and only episode number matches
        return videos.firstOrNull { f ->
            val parsed = parseEpisodeFromPath(f.path, fallbackSeason = season)
            parsed?.episode == episode
        }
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
            Regex("""(^|[^a-z])(rus|russian|ru)([^a-z]|$)|рус""").containsMatchIn(lower) -> "Русские"
            Regex("""(^|[^a-z])(eng|english|en)([^a-z]|$)|англ""").containsMatchIn(lower) -> "English"
            Regex("""(^|[^a-z])(ukr|ukrainian|uk)([^a-z]|$)|укр""").containsMatchIn(lower) -> "Українські"
            else -> fileName(path)
        }
    }
}
