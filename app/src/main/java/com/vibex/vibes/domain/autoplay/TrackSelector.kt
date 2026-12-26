package com.vibex.vibes.domain.autoplay

data class MediaTrackCandidate(
    val index: Int,
    val lang: String,
    val label: String,
    val voice: String = "",
    val subKind: String = "full"
)

data class TrackPreference(
    val audioLang: String? = null,
    val audioVoice: String? = null,
    val subtitlesEnabled: Boolean = false,
    val subLang: String? = null,
    val subKind: String? = null,
    val subLabel: String? = null
)

/**
 * Port of VibeXFilms track matching: remembers user voice/subtitle choices across releases.
 * Default when no preference saved: Russian audio (preferring dub), subtitles OFF.
 */
object TrackSelector {

    private val RE_CODEC = Regex(
        """\b(e-?ac-?3|ac-?3|dts(-?hd)?(\s*ma)?|truehd|atmos|aac|flac|opus|mp3|l?pcm)\b""",
        RegexOption.IGNORE_CASE
    )
    private val RE_DOLBY = Regex(
        """\b(dolby\s*)?digital(\s*plus)?\b|\bdd\+?(?![a-z])""",
        RegexOption.IGNORE_CASE
    )
    private val RE_BITRATE = Regex("""\d+(\.\d+)?\s*(kbps|kbit/s|кбит/с|ch\b)""", RegexOption.IGNORE_CASE)
    private val RE_CHANNELS = Regex("""\b\d\.\d\b""")
    private val RE_NON_ALNUM = Regex("""[^a-zа-яё0-9]+""")

    private val RE_FORCED = Regex("""for[cs]ed|надпис|форсир|signs|songs""", RegexOption.IGNORE_CASE)
    private val RE_FULL = Regex("""\bfull\b|полн""", RegexOption.IGNORE_CASE)
    private val RE_SDH = Regex("""sdh|hearing|глух|\bcc\b""", RegexOption.IGNORE_CASE)
    private val RE_DUB = Regex("""дубл|dub""", RegexOption.IGNORE_CASE)
    private val RE_LANG_RUS = Regex("""(^|[^a-z])(rus|ru)([^a-z]|$)|russian|рус""")
    private val RE_LANG_ENG = Regex("""(^|[^a-z])(eng|en)([^a-z]|$)|english|англ""")
    private val RE_LANG_UKR = Regex("""(^|[^a-z])(ukr|uk)([^a-z]|$)|ukrainian|укр""")

    fun normVoice(title: String?): String =
        (title ?: "").lowercase()
            .replace(RE_CODEC, " ")
            .replace(RE_DOLBY, " ")
            .replace(RE_BITRATE, " ")
            .replace(RE_CHANNELS, " ")
            .replace(RE_NON_ALNUM, "")

    fun sameVoice(a: String, b: String): Boolean {
        if (a.isEmpty() || b.isEmpty()) return false
        return a == b || (a.length >= 4 && b.length >= 4 && (a.contains(b) || b.contains(a)))
    }

    fun subKind(title: String?, isForcedFlag: Boolean = false): String {
        val raw = title.orEmpty()
        return when {
            RE_FORCED.containsMatchIn(raw) -> "forced"
            RE_SDH.containsMatchIn(raw) -> "sdh"
            isForcedFlag && !RE_FULL.containsMatchIn(raw) -> "forced"
            else -> "full"
        }
    }

    fun detectLang(languageTag: String?, label: String?): String {
        val code = AutoplayRanker.lang3(languageTag)
        if (code.length == 3 && code != "und") return code
        val text = (label ?: "").lowercase()
        return when {
            RE_LANG_RUS.containsMatchIn(text) -> "rus"
            RE_LANG_ENG.containsMatchIn(text) -> "eng"
            RE_LANG_UKR.containsMatchIn(text) -> "ukr"
            else -> ""
        }
    }

    fun pickAudioIndex(
        candidates: List<MediaTrackCandidate>,
        pref: TrackPreference,
        preferOriginalAudio: Boolean = false
    ): Int {
        if (candidates.isEmpty()) return -1
        val hasSavedPref = !pref.audioLang.isNullOrBlank() || !pref.audioVoice.isNullOrBlank()
        if (!hasSavedPref) {
            if (preferOriginalAudio) {
                val orig = candidates.indexOfFirst { it.lang.isNotEmpty() && it.lang != "rus" }
                if (orig >= 0) return orig
                return 0
            }
            // Default: Russian dub, otherwise any Russian track, otherwise first track
            val rusDub = candidates.indexOfFirst { it.lang == "rus" && RE_DUB.containsMatchIn(it.label) }
            if (rusDub >= 0) return rusDub
            val rusAny = candidates.indexOfFirst { it.lang == "rus" }
            if (rusAny >= 0) return rusAny
            return 0
        }

        val wantedVoice = normVoice(pref.audioVoice)
        val wantedLang = AutoplayRanker.lang3(pref.audioLang)

        fun langOk(c: MediaTrackCandidate): Boolean =
            wantedLang.isEmpty() || c.lang.isEmpty() || c.lang == wantedLang

        if (wantedVoice.isNotEmpty()) {
            val normalizedVoices = candidates.map { normVoice(it.voice.ifBlank { it.label }) }
            candidates.indices.firstOrNull { i ->
                normalizedVoices[i] == wantedVoice && langOk(candidates[i])
            }?.let { return it }
            candidates.indices.firstOrNull { i ->
                sameVoice(normalizedVoices[i], wantedVoice) && langOk(candidates[i])
            }?.let { return it }
        }

        if (wantedLang.isNotEmpty()) {
            candidates.indexOfFirst { it.lang == wantedLang }
                .takeIf { it >= 0 }?.let { return it }
        }

        // Fallback to Russian if saved preference is missing in this release
        return candidates.indexOfFirst { it.lang == "rus" }.takeIf { it >= 0 } ?: 0
    }

    /**
     * Returns index in candidates to enable, or -1 to keep subtitles OFF.
     */
    fun pickSubtitleIndex(candidates: List<MediaTrackCandidate>, pref: TrackPreference): Int {
        if (!pref.subtitlesEnabled || candidates.isEmpty()) return -1
        val wantedLang = AutoplayRanker.lang3(pref.subLang)
        if (wantedLang.isEmpty()) return -1

        val wantedLabel = normVoice(pref.subLabel)
        if (wantedLabel.isNotEmpty()) {
            val normalizedLabels = candidates.map { normVoice(it.label) }
            val wantedKind = pref.subKind
            if (!wantedKind.isNullOrBlank()) {
                candidates.indices.firstOrNull { i ->
                    val c = candidates[i]
                    c.lang == wantedLang && c.subKind == wantedKind && normalizedLabels[i] == wantedLabel
                }?.let { return it }
                candidates.indices.firstOrNull { i ->
                    val c = candidates[i]
                    c.lang == wantedLang && c.subKind == wantedKind && sameVoice(normalizedLabels[i], wantedLabel)
                }?.let { return it }
            }
            candidates.indices.firstOrNull { i ->
                candidates[i].lang == wantedLang && normalizedLabels[i] == wantedLabel
            }?.let { return it }
            candidates.indices.firstOrNull { i ->
                candidates[i].lang == wantedLang && sameVoice(normalizedLabels[i], wantedLabel)
            }?.let { return it }
        }

        val kinds = listOf(pref.subKind ?: "full", "full", "sdh", "forced").distinct()
        for (kind in kinds) {
            val idx = candidates.indexOfFirst { it.lang == wantedLang && it.subKind == kind }
            if (idx >= 0) return idx
        }
        return -1
    }
}
