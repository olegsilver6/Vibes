package com.vibex.vibes.domain.autoplay

import com.vibex.vibes.data.jacred.FfStream
import com.vibex.vibes.data.jacred.FfTags
import com.vibex.vibes.data.jacred.JacRedResult
import com.vibex.vibes.data.tmdb.TmdbClient
import com.vibex.vibes.torrserver.TorrServerClient
import com.vibex.vibes.torrserver.TorrentFileStat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistBuilderTest {

    @Test
    fun mapExternalSubtitles_generatesLabelsUrlsAndLanguages() {
        val torrServerClient = TorrServerClient()
        val builder = PlaylistBuilder(
            tmdbClient = TmdbClient(proxyUrlProvider = { "" }),
            torrServerClient = torrServerClient,
            proxyUrlProvider = { "" }
        )
        val subs = listOf(
            TorrentFileStat(id = 10, path = "Show/Subs/ep1.rus.srt", length = 1000L),
            TorrentFileStat(id = 11, path = "Show/Subs/ep1.eng.ass", length = 1200L)
        )

        val mapped = builder.mapExternalSubtitles(subs, hash = "deadbeef")
        assertEquals(2, mapped.size)
        assertEquals("rus", mapped[0].lang)
        assertTrue(mapped[0].url.contains("link=deadbeef&index=10&play"))
        assertEquals("eng", mapped[1].lang)
        assertTrue(mapped[1].url.contains("link=deadbeef&index=11&play"))
    }

    @Test
    fun rankCandidates_mergesSimilarAndExtraWithoutDuplicatesAndRespectsLimit() {
        val ff1080 = listOf(
            FfStream(codecType = "video", codecName = "hevc", width = 1920),
            FfStream(codecType = "audio", tags = FfTags(language = "rus", title = "Dub")),
            FfStream(codecType = "audio", tags = FfTags(language = "eng", title = "Original"))
        )
        val items = listOf(
            JacRedResult(
                title = "Movie 2024 1080p WEB-DL Dub Original",
                magnetUri = "magnet:?xt=urn:btih:1111111111111111111111111111111111111111",
                seeders = 50,
                sizeRaw = (8L * 1024 * 1024 * 1024).toDouble(),
                ffprobe = ff1080
            ),
            JacRedResult(
                title = "Movie 2024 1080p BluRay Dub Original",
                magnetUri = "magnet:?xt=urn:btih:2222222222222222222222222222222222222222",
                seeders = 30,
                sizeRaw = (10L * 1024 * 1024 * 1024).toDouble(),
                ffprobe = ff1080
            ),
            JacRedResult(
                title = "Movie 2024 720p WEB-DL Rus",
                magnetUri = "magnet:?xt=urn:btih:3333333333333333333333333333333333333333",
                seeders = 20,
                sizeRaw = (4L * 1024 * 1024 * 1024).toDouble(),
                ffprobe = listOf(
                    FfStream(codecType = "video", codecName = "h264", width = 1280),
                    FfStream(codecType = "audio", tags = FfTags(language = "rus", title = "MVO"))
                )
            )
        )
        val analyzed = items.map(AutoplayRanker::analyze)
        val pref = AutoplayRanker.preferenceFrom(items[0], originalLanguage = "en")
        val ctx = RankContext(
            isSerial = false,
            originalLanguage = "en",
            runtimeMinutes = 120,
            maxQuality = 2160,
            hdrAllowed = true
        )

        val ranked = AutoplayOrchestrator.rankCandidates(analyzed, pref, ctx, limit = 2)
        assertEquals(2, ranked.size)
        assertEquals(ranked.map { it.release.key }.distinct().size, ranked.size)
    }
}
