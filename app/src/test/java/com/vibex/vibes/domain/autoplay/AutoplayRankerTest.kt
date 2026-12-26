package com.vibex.vibes.domain.autoplay

import com.vibex.vibes.data.jacred.FfStream
import com.vibex.vibes.data.jacred.FfTags
import com.vibex.vibes.data.jacred.JacRedResult
import com.vibex.vibes.data.settings.AudioPreference
import com.vibex.vibes.data.settings.TorrentSizePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoplayRankerTest {

    @Test
    fun parseCoverage_supportsRussianAndEnglishFormats() {
        val c1 = AutoplayRanker.parseCoverage("Разделение [01x01-05 из 09] 2022 WEB-DL 2160p")
        assertNotNull(c1)
        assertEquals(CoverageResult.YES, AutoplayRanker.covers(c1, 1, 3))
        assertEquals(CoverageResult.NO, AutoplayRanker.covers(c1, 1, 7))

        val c2 = AutoplayRanker.parseCoverage("Сериал (1 сезон: 1-9 серии из 9) 1080p")
        assertEquals(CoverageResult.YES, AutoplayRanker.covers(c2, 1, 9))
        assertEquals(CoverageResult.NO, AutoplayRanker.covers(c2, 2, 1))

        val c3 = AutoplayRanker.parseCoverage("The Last of Us S01E01-E04 2160p HDR")
        assertEquals(CoverageResult.YES, AutoplayRanker.covers(c3, 1, 4))
        assertEquals(CoverageResult.NO, AutoplayRanker.covers(c3, 1, 5))

        val c4 = AutoplayRanker.parseCoverage("Stranger Things S01-S04 1080p")
        assertEquals(CoverageResult.YES, AutoplayRanker.covers(c4, 3, 2))
        assertEquals(CoverageResult.NO, AutoplayRanker.covers(c4, 5, 1))

        assertNull(AutoplayRanker.parseCoverage("Inception 2010 BDRip 1080p"))
    }

    @Test
    fun analyze_rejectsDvProfile5AndCamRip() {
        val dvOnly = AutoplayRanker.analyze(
            JacRedResult(
                title = "Dune 2021 2160p Dolby Vision Profile 5 WEB-DL",
                magnetUri = "magnet:?xt=urn:btih:111",
                seeders = 100
            )
        )
        assertTrue(dvOnly.isDvOnly)

        val cam = AutoplayRanker.analyze(
            JacRedResult(
                title = "Movie 2025 CAMRip 1080p",
                magnetUri = "magnet:?xt=urn:btih:222",
                seeders = 500
            )
        )
        assertTrue(cam.isBadCam)

        val hdr10 = AutoplayRanker.analyze(
            JacRedResult(
                title = "Dune 2021 2160p HDR10 Dolby Vision HEVC",
                magnetUri = "magnet:?xt=urn:btih:333",
                seeders = 80
            )
        )
        assertTrue(hdr10.isHdr)
        assertFalse(hdr10.isDvOnly)
    }

    @Test
    fun rank_allowsDvAndPrefers4kRemuxOver1080pWhileExcludingCam() {
        val ffFull = listOf(
            FfStream(codecType = "video", codecName = "hevc", width = 3840),
            FfStream(codecType = "audio", codecName = "eac3", tags = FfTags("rus", "Дубляж")),
            FfStream(codecType = "audio", codecName = "eac3", tags = FfTags("eng", "Original")),
            FfStream(codecType = "subtitle", codecName = "subrip", tags = FfTags("rus", "Full")),
            FfStream(codecType = "subtitle", codecName = "subrip", tags = FfTags("eng", "Full"))
        )
        val ff1080 = ffFull.map { if (it.codecType == "video") it.copy(width = 1920) else it }
        val remux4kDv = JacRedResult(
            title = "Interstellar 2014 2160p UHD BDRemux Dolby Vision HDR10 HEVC | Dub, Eng | Red Head Sound",
            magnetUri = "magnet:?xt=urn:btih:remux4k",
            seeders = 40,
            sizeRaw = (65L * 1024 * 1024 * 1024).toDouble(), // ~52 Mbps for 169 min
            ffprobe = ffFull
        )
        val web1080 = JacRedResult(
            title = "Interstellar 2014 1080p WEB-DL | Dub, Eng",
            magnetUri = "magnet:?xt=urn:btih:web1080",
            seeders = 80,
            sizeRaw = (8L * 1024 * 1024 * 1024).toDouble(),
            ffprobe = ff1080
        )
        val dvP5 = JacRedResult(
            title = "Interstellar 2014 2160p DV Profile 5 HEVC | Dub",
            magnetUri = "magnet:?xt=urn:btih:dvp5",
            seeders = 25,
            sizeRaw = (20L * 1024 * 1024 * 1024).toDouble(),
            ffprobe = ffFull
        )
        val cam = JacRedResult(
            title = "Interstellar 2014 CAMRip | Dub",
            magnetUri = "magnet:?xt=urn:btih:cam",
            seeders = 900,
            sizeRaw = (2L * 1024 * 1024 * 1024).toDouble()
        )
        val ranked = AutoplayRanker.rank(
            results = listOf(cam, web1080, dvP5, remux4kDv),
            ctx = RankContext(
                isSerial = false,
                originalLanguage = "en",
                runtimeMinutes = 169,
                maxQuality = 2160,
                hdrAllowed = true
            )
        )
        assertTrue(ranked.none { it.release.key == "magnet:?xt=urn:btih:cam" })
        assertTrue(ranked.any { it.release.key == "magnet:?xt=urn:btih:dvp5" })
        assertEquals("magnet:?xt=urn:btih:remux4k", ranked.first().release.key)
    }

    @Test
    fun rank_neverEmptyWhenNonCamExistsEvenWithoutTagsOrSeeders() {
        val bare = JacRedResult(
            title = "Obscure Movie 2020",
            magnetUri = "magnet:?xt=urn:btih:bare",
            seeders = 0
        )
        val cam = JacRedResult(
            title = "Obscure Movie 2020 TS",
            magnetUri = "magnet:?xt=urn:btih:ts",
            seeders = 500
        )
        val ranked = AutoplayRanker.rank(
            results = listOf(cam, bare),
            ctx = RankContext(
                isSerial = false,
                originalLanguage = "en",
                runtimeMinutes = 100
            )
        )
        assertEquals(1, ranked.size)
        assertEquals("magnet:?xt=urn:btih:bare", ranked.first().release.key)
    }

    @Test
    fun rank_recognizesRussianStudioWithoutFfprobe() {
        val studio = JacRedResult(
            title = "Silo S01 2023 1080p | LostFilm",
            magnetUri = "magnet:?xt=urn:btih:lostfilm",
            seeders = 15
        )
        assertEquals(1, AutoplayRanker.analyze(studio).rusAudioCount)
    }

    @Test
    fun studios_matchesSameStudioAcrossReleases() {
        assertTrue(
            AutoplayRanker.sameStudio(
                "Severance S01 2160p | LostFilm, HDRezka",
                "Severance S02 2160p HDR | LostFilm"
            )
        )
        assertFalse(
            AutoplayRanker.sameStudio(
                "Severance S01 2160p | LostFilm",
                "Severance S02 2160p | Kubik v Kube"
            )
        )
    }

    @Test
    fun rank_strictlyExcludes4kAndHdrDvWhenSettingsDisableThem() {
        val uhd4kSdr = JacRedResult(
            title = "Movie 2024 2160p WEB-DL SDR HEVC | Dub",
            magnetUri = "magnet:?xt=urn:btih:uhd4ksdr",
            seeders = 200
        )
        val fhdHdr = JacRedResult(
            title = "Movie 2024 1080p HDR10 WEB-DL HEVC | Dub",
            magnetUri = "magnet:?xt=urn:btih:fhdhdr",
            seeders = 150
        )
        val fhdDv = JacRedResult(
            title = "Movie 2024 1080p Dolby Vision WEB-DL HEVC | Dub",
            magnetUri = "magnet:?xt=urn:btih:fhddv",
            seeders = 120
        )
        val fhdSdr = JacRedResult(
            title = "Movie 2024 1080p WEB-DL | Dub",
            magnetUri = "magnet:?xt=urn:btih:fhdsdr",
            seeders = 20
        )

        // When 1080p + no HDR, even fallback must strictly reject 4K, HDR10, and Dolby Vision
        val restricted = AutoplayRanker.rank(
            results = listOf(uhd4kSdr, fhdHdr, fhdDv, fhdSdr),
            ctx = RankContext(
                isSerial = false,
                originalLanguage = "en",
                runtimeMinutes = 110,
                maxQuality = 1080,
                hdrAllowed = false
            )
        )
        assertEquals(1, restricted.size)
        assertEquals("magnet:?xt=urn:btih:fhdsdr", restricted.first().release.key)

        // If ONLY 4K / HDR / DV exist and settings are 1080p + no HDR, result must be empty
        val noneAllowed = AutoplayRanker.rank(
            results = listOf(uhd4kSdr, fhdHdr, fhdDv),
            ctx = RankContext(
                isSerial = false,
                originalLanguage = "en",
                runtimeMinutes = 110,
                maxQuality = 1080,
                hdrAllowed = false
            )
        )
        assertTrue(noneAllowed.isEmpty())
    }

    @Test
    fun rank_sizePresetPrefersSmallerReleaseAndFallsBackWhenOnlyLargeExists() {
        val ff4k = listOf(
            FfStream(codecType = "video", codecName = "hevc", width = 3840),
            FfStream(codecType = "audio", codecName = "eac3", tags = FfTags("rus", "Дубляж")),
            FfStream(codecType = "audio", codecName = "eac3", tags = FfTags("eng", "Original")),
            FfStream(codecType = "subtitle", codecName = "subrip", tags = FfTags("rus", "Full")),
            FfStream(codecType = "subtitle", codecName = "subrip", tags = FfTags("eng", "Full"))
        )
        val ff1080 = ff4k.map { if (it.codecType == "video") it.copy(width = 1920) else it }
        val remux65gb = JacRedResult(
            title = "Movie 2024 2160p UHD BDRemux HDR10 HEVC | Dub, Eng",
            magnetUri = "magnet:?xt=urn:btih:remux65",
            seeders = 80,
            sizeRaw = (65L * 1024 * 1024 * 1024).toDouble(),
            ffprobe = ff4k
        )
        val compact8gb = JacRedResult(
            title = "Movie 2024 1080p WEB-DL HEVC | Dub, Eng",
            magnetUri = "magnet:?xt=urn:btih:compact8",
            seeders = 25,
            sizeRaw = (8L * 1024 * 1024 * 1024).toDouble(),
            ffprobe = ff1080
        )

        val compactRanked = AutoplayRanker.rank(
            results = listOf(remux65gb, compact8gb),
            ctx = RankContext(
                isSerial = false,
                originalLanguage = "en",
                runtimeMinutes = 120,
                sizePreset = TorrentSizePreset.COMPACT
            )
        )
        assertEquals("magnet:?xt=urn:btih:compact8", compactRanked.first().release.key)

        val balancedRanked = AutoplayRanker.rank(
            results = listOf(remux65gb, compact8gb),
            ctx = RankContext(
                isSerial = false,
                originalLanguage = "en",
                runtimeMinutes = 120,
                sizePreset = TorrentSizePreset.BALANCED
            )
        )
        assertEquals("magnet:?xt=urn:btih:compact8", balancedRanked.first().release.key)

        val fallbackOnlyLarge = AutoplayRanker.rank(
            results = listOf(remux65gb),
            ctx = RankContext(
                isSerial = false,
                originalLanguage = "en",
                runtimeMinutes = 120,
                sizePreset = TorrentSizePreset.COMPACT
            )
        )
        assertEquals(1, fallbackOnlyLarge.size)
        assertEquals("magnet:?xt=urn:btih:remux65", fallbackOnlyLarge.first().release.key)
    }

    @Test
    fun rank_originalAudioPreferencePrefersOriginalOverRussianOnly() {
        val ffRusOnly = listOf(
            FfStream(codecType = "video", codecName = "hevc", width = 1920),
            FfStream(codecType = "audio", codecName = "eac3", tags = FfTags("rus", "Дубляж"))
        )
        val ffOrig = listOf(
            FfStream(codecType = "video", codecName = "hevc", width = 1920),
            FfStream(codecType = "audio", codecName = "eac3", tags = FfTags("eng", "Original")),
            FfStream(codecType = "subtitle", codecName = "subrip", tags = FfTags("rus", "Full"))
        )
        val rusOnly = JacRedResult(
            title = "Film 2024 1080p WEB-DL HEVC | Dub",
            magnetUri = "magnet:?xt=urn:btih:rusonly",
            seeders = 150,
            sizeRaw = (7L * 1024 * 1024 * 1024).toDouble(),
            ffprobe = ffRusOnly
        )
        val origOnly = JacRedResult(
            title = "Film 2024 1080p WEB-DL HEVC | Eng, Sub",
            magnetUri = "magnet:?xt=urn:btih:origonly",
            seeders = 20,
            sizeRaw = (7L * 1024 * 1024 * 1024).toDouble(),
            ffprobe = ffOrig
        )

        val ranked = AutoplayRanker.rank(
            results = listOf(rusOnly, origOnly),
            ctx = RankContext(
                isSerial = false,
                originalLanguage = "en",
                runtimeMinutes = 110,
                audioPreference = AudioPreference.ORIGINAL
            )
        )
        assertEquals("magnet:?xt=urn:btih:origonly", ranked.first().release.key)
    }

    @Test
    fun rank_penalizesLegacyWebDlRipAviEvenWithMoreSeeders() {
        val legacyAvi = JacRedResult(
            title = "Гарри Поттер / Harry Potter / Сезон: 1 / Серии: 1 из 8 [2026, WEB-DLRip] Dub [1.9 GB]",
            magnetUri = "magnet:?xt=urn:btih:2b9992e96c9b42ff16c436685e6e7a18df54770e&dn=hp_avi",
            seeders = 500,
            sizeRaw = (2L * 1024 * 1024 * 1024).toDouble()
        )
        val webDlUnknownRes = JacRedResult(
            title = "Гарри Поттер / Harry Potter / Сезон: 1 / Серии: 1 из 8 [2026, WEB-DL] Dub [3.5 GB]",
            magnetUri = "magnet:?xt=urn:btih:1111111111111111111111111111111111111111&dn=hp_webdl",
            seeders = 15,
            sizeRaw = (3.5 * 1024 * 1024 * 1024)
        )
        val webDl720 = JacRedResult(
            title = "Гарри Поттер / Harry Potter / Сезон: 1 / Серии: 1 из 8 [2026, 720p, WEB-DL] Dub",
            magnetUri = "magnet:?xt=urn:btih:2222222222222222222222222222222222222222&dn=hp_720",
            seeders = 10,
            sizeRaw = (2.5 * 1024 * 1024 * 1024)
        )

        assertTrue(AutoplayRanker.analyze(legacyAvi).isLegacyRip)
        assertFalse(AutoplayRanker.analyze(webDlUnknownRes).isLegacyRip)

        val rankedFallbackOnly = AutoplayRanker.rank(
            results = listOf(legacyAvi, webDlUnknownRes),
            ctx = RankContext(
                isSerial = true,
                originalLanguage = "en",
                runtimeMinutes = 45,
                targetSeason = 1,
                targetEpisode = 1
            )
        )
        assertEquals(webDlUnknownRes.uniqueKey, rankedFallbackOnly.first().release.key)

        val rankedWith720 = AutoplayRanker.rank(
            results = listOf(legacyAvi, webDl720),
            ctx = RankContext(
                isSerial = true,
                originalLanguage = "en",
                runtimeMinutes = 45,
                targetSeason = 1,
                targetEpisode = 1
            )
        )
        assertEquals(webDl720.uniqueKey, rankedWith720.first().release.key)

        // Legacy rip is still returned as last resort when it's the only non-CAM release
        val onlyLegacy = AutoplayRanker.rank(
            results = listOf(legacyAvi),
            ctx = RankContext(
                isSerial = true,
                originalLanguage = "en",
                runtimeMinutes = 45,
                targetSeason = 1,
                targetEpisode = 1
            )
        )
        assertEquals(1, onlyLegacy.size)
        assertEquals(legacyAvi.uniqueKey, onlyLegacy.first().release.key)
    }

    @Test
    fun rank_skipKeysMatchesByBtihInfoHashAcrossMagnetVariants() {
        val fullMagnet = JacRedResult(
            title = "Show S01E01 2026 1080p WEB-DL | Dub",
            magnetUri = "magnet:?xt=urn:btih:2B9992E96C9B42FF16C436685E6E7A18DF54770E&dn=Show&tr=http://tracker",
            seeders = 100
        )
        val other = JacRedResult(
            title = "Show S01E01 2026 720p WEB-DL | Dub",
            magnetUri = "magnet:?xt=urn:btih:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa&dn=Show720",
            seeders = 20
        )
        val ranked = AutoplayRanker.rank(
            results = listOf(fullMagnet, other),
            ctx = RankContext(
                isSerial = true,
                originalLanguage = "en",
                runtimeMinutes = 45,
                targetSeason = 1,
                targetEpisode = 1,
                skipKeys = setOf("2b9992e96c9b42ff16c436685e6e7a18df54770e")
            )
        )
        assertEquals(1, ranked.size)
        assertEquals(other.uniqueKey, ranked.first().release.key)
    }

    @Test
    fun rankSimilar_prioritizesMatchingStudioResolutionHdrAndSize() {
        val gb = 1024.0 * 1024.0 * 1024.0
        val selected = JacRedResult(
            title = "Severance S02 2025 2160p WEB-DL HDR10 | LostFilm",
            magnetUri = "magnet:?xt=urn:btih:1111111111111111111111111111111111111111",
            seeders = 10,
            sizeRaw = 20.0 * gb
        )
        val sameStudioSimilar = JacRedResult(
            title = "Severance S02 2025 2160p WEB-DL HDR10 | LostFilm",
            magnetUri = "magnet:?xt=urn:btih:2222222222222222222222222222222222222222",
            seeders = 25,
            sizeRaw = 22.0 * gb
        )
        val differentStudio1080Sdr = JacRedResult(
            title = "Severance S02 2025 1080p WEB-DL | HDRezka",
            magnetUri = "magnet:?xt=urn:btih:3333333333333333333333333333333333333333",
            seeders = 90,
            sizeRaw = 4.0 * gb
        )
        val wrongSeason = JacRedResult(
            title = "Severance S01 2022 2160p WEB-DL HDR10 | LostFilm",
            magnetUri = "magnet:?xt=urn:btih:4444444444444444444444444444444444444444",
            seeders = 120,
            sizeRaw = 20.0 * gb
        )

        val ref = AutoplayRanker.preferenceFrom(selected, originalLanguage = "en")
        val ranked = AutoplayRanker.rankSimilar(
            analyzedReleases = listOf(selected, sameStudioSimilar, differentStudio1080Sdr, wrongSeason)
                .map(AutoplayRanker::analyze),
            reference = ref,
            ctx = RankContext(
                isSerial = true,
                originalLanguage = "en",
                runtimeMinutes = 50,
                targetSeason = 2,
                targetEpisode = 3,
                skipKeys = setOf(selected.uniqueKey)
            ),
            limit = 3
        )
        assertEquals(2, ranked.size)
        assertEquals(sameStudioSimilar.uniqueKey, ranked.first().release.key)
        assertFalse(ranked.any { it.release.key == selected.uniqueKey })
        assertFalse(ranked.any { it.release.key == wrongSeason.uniqueKey })
    }

    @Test
    fun rankSimilar_avoidDecodeFormatDemotesLegacyAviAndDvOnly() {
        val gb = 1024.0 * 1024.0 * 1024.0
        val brokenAvi = JacRedResult(
            title = "Harry Potter S01E01 2026 XviD AVI | Dub",
            magnetUri = "magnet:?xt=urn:btih:5555555555555555555555555555555555555555",
            seeders = 50,
            sizeRaw = 1.0 * gb
        )
        val anotherAvi = JacRedResult(
            title = "Harry Potter S01E01 2026 DVDRip XviD AVI | Dub",
            magnetUri = "magnet:?xt=urn:btih:6666666666666666666666666666666666666666",
            seeders = 80,
            sizeRaw = 1.1 * gb
        )
        val cleanWebDl = JacRedResult(
            title = "Harry Potter S01E01 2026 1080p WEB-DL H264 | Dub",
            magnetUri = "magnet:?xt=urn:btih:7777777777777777777777777777777777777777",
            seeders = 15,
            sizeRaw = 2.0 * gb
        )

        val ref = AutoplayRanker.preferenceFrom(brokenAvi, originalLanguage = "en")
            .copy(avoidDecodeFormat = true)
        val ranked = AutoplayRanker.rankSimilar(
            analyzedReleases = listOf(brokenAvi, anotherAvi, cleanWebDl).map(AutoplayRanker::analyze),
            reference = ref,
            ctx = RankContext(
                isSerial = true,
                originalLanguage = "en",
                runtimeMinutes = 50,
                targetSeason = 1,
                targetEpisode = 1,
                skipKeys = setOf(brokenAvi.uniqueKey)
            )
        )
        assertEquals(cleanWebDl.uniqueKey, ranked.first().release.key)
    }

    @Test
    fun rankSimilarAndRankAnalyzed_doNotMutateInputAnalyzedReleases() {
        val gb = 1024.0 * 1024.0 * 1024.0
        val r1 = JacRedResult(
            title = "Movie 2024 2160p WEB-DL HDR10 | Dub",
            magnetUri = "magnet:?xt=urn:btih:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
            seeders = 40,
            sizeRaw = 20.0 * gb
        )
        val r2 = JacRedResult(
            title = "Movie 2024 1080p WEB-DL | Dub",
            magnetUri = "magnet:?xt=urn:btih:bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
            seeders = 25,
            sizeRaw = 8.0 * gb
        )
        val analyzed = listOf(r1, r2).map(AutoplayRanker::analyze)
        val initialScores = analyzed.map { it.score }
        val ctx = RankContext(isSerial = false, originalLanguage = "en", runtimeMinutes = 120)
        val ref = AutoplayRanker.preferenceFrom(r1, originalLanguage = "en")

        val similar = AutoplayRanker.rankSimilar(analyzed, ref, ctx)
        val ranked = AutoplayRanker.rankAnalyzed(analyzed, ctx)

        assertTrue(similar.isNotEmpty())
        assertTrue(ranked.isNotEmpty())
        assertEquals(initialScores, analyzed.map { it.score })
    }
}
