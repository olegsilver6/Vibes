package com.vibex.vibes.domain.autoplay

import com.vibex.vibes.torrserver.TorrentFileStat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeFileMatcherTest {

    private val gb = 1024L * 1024L * 1024L

    @Test
    fun selectMainMovieFile_picksLargestVideoAndRejectsDiscImages() {
        val files = listOf(
            TorrentFileStat(1, "Movie/Sample.mkv", 50_000_000),
            TorrentFileStat(2, "Movie/MainFeature.mkv", 18_000_000_000),
            TorrentFileStat(3, "Movie/ReadMe.txt", 1024)
        )
        val picked = EpisodeFileMatcher.selectMainMovieFile(files)
        assertNotNull(picked)
        assertEquals(2, picked?.id)

        val disc = listOf(
            TorrentFileStat(1, "BDMV/STREAM/00001.m2ts", 30_000_000_000)
        )
        assertNull(EpisodeFileMatcher.selectMainMovieFile(disc))
    }

    @Test
    fun selectEpisodeFile_matchesSxxExxAndRussianNaming() {
        val files = listOf(
            TorrentFileStat(1, "Show/S01/Show.S01E01.mkv", 1_000_000_000),
            TorrentFileStat(2, "Show/S01/Show.S01E02.mkv", 1_000_000_000),
            TorrentFileStat(3, "Show/S01/Show.S01E03.mkv", 1_000_000_000),
            TorrentFileStat(4, "Show/S02/Show.2x01.mkv", 1_000_000_000)
        )
        assertEquals(3, EpisodeFileMatcher.selectEpisodeFile(files, 1, 3)?.id)
        assertEquals(4, EpisodeFileMatcher.selectEpisodeFile(files, 2, 1)?.id)

        val ruFiles = listOf(
            TorrentFileStat(10, "Сезон 2/01 серия.mkv", 900_000_000),
            TorrentFileStat(11, "Сезон 2/02 серия.mkv", 900_000_000)
        )
        assertEquals(11, EpisodeFileMatcher.selectEpisodeFile(ruFiles, 2, 2)?.id)
    }

    @Test
    fun findExternalSubtitles_matchesMatchingEpisodeSubs() {
        val video = TorrentFileStat(1, "Show/Show.S01E02.mkv", 1_000_000_000)
        val files = listOf(
            video,
            TorrentFileStat(2, "Show/Subs/Show.S01E02.rus.srt", 50_000),
            TorrentFileStat(3, "Show/Subs/Show.S01E01.rus.srt", 50_000),
            TorrentFileStat(4, "Show/Subs/Show.S01E02.eng.vtt", 48_000)
        )
        val subs = EpisodeFileMatcher.findExternalSubtitles(files, video, isSerial = true, targetSeason = 1, targetEpisode = 2)
        assertEquals(listOf(2, 4), subs.map { it.id })
        assertEquals("Русские", EpisodeFileMatcher.subtitleLabel(subs[0].path))
        assertEquals("English", EpisodeFileMatcher.subtitleLabel(subs[1].path))
    }

    @Test
    fun singleMovieFile_alwaysSelectedEvenWithGenericName() {
        val files = listOf(
            TorrentFileStat(id = 1, path = "movie_12345.mkv", length = 12 * gb),
            TorrentFileStat(id = 2, path = "movie_12345.srt", length = 100_000L)
        )
        val match = EpisodeFileMatcher.selectMovieFileForDetails(
            files = files,
            title = "Человек-паук",
            originalTitle = "Spider-Man",
            year = "2002"
        )
        assertNotNull(match)
        assertTrue(match!!.confident)
        assertEquals(1, match.file.id)
    }

    @Test
    fun filtersSampleTrailerAndBonus() {
        val files = listOf(
            TorrentFileStat(id = 1, path = "Spider-Man.2002/Sample/sample.mkv", length = 150 * 1024 * 1024L),
            TorrentFileStat(id = 2, path = "Spider-Man.2002/Extras/trailer.mkv", length = 80 * 1024 * 1024L),
            TorrentFileStat(id = 3, path = "Spider-Man.2002/Extras/Making Of Spider-Man.mkv", length = 2 * gb),
            TorrentFileStat(id = 4, path = "Spider-Man.2002/Spider-Man.2002.1080p.mkv", length = 14 * gb)
        )
        val match = EpisodeFileMatcher.selectMovieFileForDetails(
            files = files,
            title = "Человек-паук",
            originalTitle = "Spider-Man",
            year = "2002"
        )
        assertNotNull(match)
        assertTrue(match!!.confident)
        assertEquals(4, match.file.id)
    }

    @Test
    fun theatricalVsDirectorsCut_picksLargerFile() {
        val files = listOf(
            TorrentFileStat(id = 1, path = "Blade.Runner/Blade.Runner.1982.Theatrical.Cut.1080p.mkv", length = 11 * gb),
            TorrentFileStat(id = 2, path = "Blade.Runner/Blade.Runner.1982.Directors.Cut.1080p.mkv", length = 15 * gb)
        )
        val match = EpisodeFileMatcher.selectMovieFileForDetails(
            files = files,
            title = "Бегущий по лезвию",
            originalTitle = "Blade Runner",
            year = "1982"
        )
        assertNotNull(match)
        assertTrue(match!!.confident)
        assertEquals(2, match.file.id)
    }

    @Test
    fun spiderManTrilogy_picksCorrectPartByTitleAndYear() {
        val files = listOf(
            TorrentFileStat(id = 1, path = "Spider-Man.Trilogy/01. Spider-Man (2002) 1080p.mkv", length = 10 * gb),
            TorrentFileStat(id = 2, path = "Spider-Man.Trilogy/02. Spider-Man 2 (2004) 1080p.mkv", length = 11 * gb),
            TorrentFileStat(id = 3, path = "Spider-Man.Trilogy/03. Spider-Man 3 (2007) 1080p.mkv", length = 13 * gb)
        )
        val p1 = EpisodeFileMatcher.selectMovieFileForDetails(files, "Человек-паук", "Spider-Man", "2002")
        val p2 = EpisodeFileMatcher.selectMovieFileForDetails(files, "Человек-паук 2", "Spider-Man 2", "2004")
        val p3 = EpisodeFileMatcher.selectMovieFileForDetails(files, "Человек-паук 3: Враг в отражении", "Spider-Man 3", "2007")

        assertEquals(1, p1!!.file.id)
        assertTrue(p1.confident)
        assertEquals(2, p2!!.file.id)
        assertTrue(p2.confident)
        assertEquals(3, p3!!.file.id)
        assertTrue(p3.confident)
    }

    @Test
    fun spiderManAnthologyRuWithoutYears_picksCorrectPart() {
        val files = listOf(
            TorrentFileStat(id = 1, path = "Сборник/Человек-паук.mkv", length = 9 * gb),
            TorrentFileStat(id = 2, path = "Сборник/Человек-паук 2.mkv", length = 12 * gb)
        )
        val p1 = EpisodeFileMatcher.selectMovieFileForDetails(files, "Человек-паук", "Spider-Man", "2002")
        val p2 = EpisodeFileMatcher.selectMovieFileForDetails(files, "Человек-паук 2", "Spider-Man 2", "2004")

        assertEquals(1, p1!!.file.id)
        assertTrue(p1.confident)
        assertEquals(2, p2!!.file.id)
        assertTrue(p2.confident)
    }

    @Test
    fun romanNumerals_distinguishParts() {
        val files = listOf(
            TorrentFileStat(id = 1, path = "Collection/Godfather I.1080p.mkv", length = 10 * gb),
            TorrentFileStat(id = 2, path = "Collection/Godfather II.1080p.mkv", length = 14 * gb),
            TorrentFileStat(id = 3, path = "Collection/Godfather III.1080p.mkv", length = 11 * gb)
        )
        val m1 = EpisodeFileMatcher.selectMovieFileForDetails(files, "Крёстный отец", "The Godfather", "1972")
        val m2 = EpisodeFileMatcher.selectMovieFileForDetails(files, "Крёстный отец 2", "The Godfather Part II", "1974")
        val m3 = EpisodeFileMatcher.selectMovieFileForDetails(files, "Крёстный отец 3", "The Godfather Part III", "1990")

        assertEquals(1, m1!!.file.id)
        assertEquals(2, m2!!.file.id)
        assertEquals(3, m3!!.file.id)
    }

    @Test
    fun matrixSequelsWithoutNumbers_distinguishedBySubtitleWords() {
        val files = listOf(
            TorrentFileStat(id = 1, path = "Matrix.Collection/The.Matrix.Reloaded.1080p.mkv", length = 13 * gb),
            TorrentFileStat(id = 2, path = "Matrix.Collection/The.Matrix.Revolutions.1080p.mkv", length = 12 * gb)
        )
        val reloaded = EpisodeFileMatcher.selectMovieFileForDetails(
            files = files,
            title = "Матрица: Перезагрузка",
            originalTitle = "The Matrix Reloaded",
            year = "2003"
        )
        val revolutions = EpisodeFileMatcher.selectMovieFileForDetails(
            files = files,
            title = "Матрица: Революция",
            originalTitle = "The Matrix Revolutions",
            year = "2003"
        )
        assertEquals(1, reloaded!!.file.id)
        assertTrue(reloaded.confident)
        assertEquals(2, revolutions!!.file.id)
        assertTrue(revolutions.confident)
    }

    @Test
    fun anthologyMissingRequestedMovie_returnsNotConfident() {
        val files = listOf(
            TorrentFileStat(id = 1, path = "Spider-Man.Dilogy/01. Spider-Man (2002).mkv", length = 10 * gb),
            TorrentFileStat(id = 2, path = "Spider-Man.Dilogy/02. Spider-Man 2 (2004).mkv", length = 11 * gb)
        )
        val p3 = EpisodeFileMatcher.selectMovieFileForDetails(
            files = files,
            title = "Человек-паук 3: Враг в отражении",
            originalTitle = "Spider-Man 3",
            year = "2007"
        )
        assertNotNull(p3)
        assertFalse(p3!!.confident)
    }

    @Test
    fun bdmvDiscRip_picksLargestM2ts() {
        val files = listOf(
            TorrentFileStat(id = 1, path = "MOVIE/BDMV/STREAM/00001.m2ts", length = 500 * 1024 * 1024L),
            TorrentFileStat(id = 2, path = "MOVIE/BDMV/STREAM/00010.m2ts", length = 38 * gb)
        )
        val match = EpisodeFileMatcher.selectMovieFileForDetails(
            files = files,
            title = "Интерстеллар",
            originalTitle = "Interstellar",
            year = "2014"
        )
        assertNotNull(match)
        assertTrue(match!!.confident)
        assertEquals(2, match.file.id)
    }

    @Test
    fun subtitleIndex_matchesLargeMultiSeasonPackWithParityToDirectSearch() {
        val files = mutableListOf<TorrentFileStat>()
        val videos = mutableListOf<Pair<TorrentFileStat, ParsedEpisode>>()
        var id = 1
        for (season in 1..4) {
            for (ep in 1..25) {
                val code = "S%02dE%02d".format(season, ep)
                val video = TorrentFileStat(id++, "Show/$code/Show.$code.1080p.mkv", gb)
                files.add(video)
                videos.add(video to ParsedEpisode(season, ep))
                files.add(TorrentFileStat(id++, "Show/Subs/Show.$code.rus.srt", 40_000L))
                files.add(TorrentFileStat(id++, "Show/Subs/Show.$code.eng.srt", 38_000L))
            }
        }
        // Unparsed subtitle that only matches by target base name
        val specialVideo = videos.first().first
        val unparsedSub = TorrentFileStat(id, "Show/Extras/Show.S01E01.1080p.commentary.srt", 12_000L)
        files.add(unparsedSub)

        val index = EpisodeFileMatcher.buildSubtitleIndex(files, fallbackSeason = 1)
        for ((video, parsed) in videos) {
            val expected = EpisodeFileMatcher.findExternalSubtitles(
                files = files,
                targetVideo = video,
                isSerial = true,
                targetSeason = parsed.season,
                targetEpisode = parsed.episode
            ).map { it.id }.toSet()
            val actual = index.matchForEpisode(video, parsed.season, parsed.episode)
                .map { it.id }.toSet()
            assertEquals("Mismatch for $parsed", expected, actual)
        }
        assertTrue(index.matchForEpisode(specialVideo, 1, 1).any { it.id == unparsedSub.id })
    }
}
