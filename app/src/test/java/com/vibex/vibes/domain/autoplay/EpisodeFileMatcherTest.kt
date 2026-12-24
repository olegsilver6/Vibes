package com.vibex.vibes.domain.autoplay

import com.vibex.vibes.torrserver.TorrentFileStat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class EpisodeFileMatcherTest {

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
}
