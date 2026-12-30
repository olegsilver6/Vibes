package com.vibex.vibes.domain.autoplay

import com.vibex.vibes.data.tmdb.TmdbDetails
import com.vibex.vibes.data.tmdb.TmdbEpisode
import com.vibex.vibes.data.tmdb.TmdbSeason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NextEpisodeResolverTest {

    private fun episodeItem(fileId: Int, season: Int, episode: Int) = EpisodePlaylistItem(
        season = season,
        episode = episode,
        title = "S${season}E$episode",
        fileId = fileId,
        path = "show_s${season}e$episode.mkv",
        streamUrl = "http://127.0.0.1:9085/stream/$fileId?play",
        stillUrl = null,
        externalSubtitles = emptyList()
    )

    private fun tvDetails(seasons: List<TmdbSeason>) = TmdbDetails(
        id = 1399,
        name = "Game of Thrones",
        seasons = seasons
    )

    private fun session(
        mediaType: String = "tv",
        season: Int = 2,
        episode: Int = 10,
        fileId: Int = 10,
        playlist: List<EpisodePlaylistItem> = emptyList(),
        details: TmdbDetails? = null
    ) = PlaybackSession(
        mediaKey = "$mediaType:1399",
        tmdbId = 1399,
        mediaType = mediaType,
        title = "Game of Thrones",
        originalTitle = "Game of Thrones",
        posterPath = null,
        backdropPath = null,
        year = "2011",
        rating = 8.4,
        torrentHash = "hash",
        torrentTitle = "GoT S02 1080p",
        torrentLink = "magnet:?xt=urn:btih:hash",
        torrentDetails = null,
        fileId = fileId,
        filePath = "show.mkv",
        streamUrl = "http://127.0.0.1:9085/stream/show.mkv?play",
        statUrl = "http://127.0.0.1:9085/stream/show.mkv?stat",
        externalSubtitles = emptyList(),
        ffprobe = null,
        startPositionMs = 0L,
        season = season,
        episode = episode,
        playlist = playlist,
        tmdbDetails = details
    )

    @Test
    fun resolveNext_returnsInPlaylistWhenNextFileExistsInCurrentTorrent() {
        val e9 = episodeItem(fileId = 9, season = 2, episode = 9)
        val e10 = episodeItem(fileId = 10, season = 2, episode = 10)
        val s = session(season = 2, episode = 9, fileId = 9, playlist = listOf(e9, e10))

        val target = NextEpisodeResolver.resolveNext(s)
        assertTrue(target is NextEpisodeTarget.InPlaylist)
        assertEquals(e10, (target as NextEpisodeTarget.InPlaylist).item)
    }

    @Test
    fun resolveNext_returnsAutoplayNextSeasonOnSeasonFinale() {
        val e10 = episodeItem(fileId = 10, season = 2, episode = 10)
        val details = tvDetails(
            listOf(
                TmdbSeason(seasonNumber = 1, episodeCount = 10),
                TmdbSeason(seasonNumber = 2, episodeCount = 10),
                TmdbSeason(seasonNumber = 3, episodeCount = 10)
            )
        )
        val s = session(season = 2, episode = 10, fileId = 10, playlist = listOf(e10), details = details)

        val target = NextEpisodeResolver.resolveNext(s)
        assertEquals(NextEpisodeTarget.AutoplayNext(season = 3, episode = 1), target)
    }

    @Test
    fun resolveNext_returnsAutoplayNextEpisodeWhenCurrentPackIsIncomplete() {
        val e5 = episodeItem(fileId = 5, season = 2, episode = 5)
        val details = tvDetails(listOf(TmdbSeason(seasonNumber = 2, episodeCount = 10)))
        val s = session(season = 2, episode = 5, fileId = 5, playlist = listOf(e5), details = details)

        val target = NextEpisodeResolver.resolveNext(s)
        assertEquals(NextEpisodeTarget.AutoplayNext(season = 2, episode = 6), target)
    }

    @Test
    fun resolveNext_returnsNullOnSeriesFinale() {
        val e6 = episodeItem(fileId = 6, season = 8, episode = 6)
        val details = tvDetails(
            listOf(
                TmdbSeason(seasonNumber = 7, episodeCount = 7),
                TmdbSeason(seasonNumber = 8, episodeCount = 6)
            )
        )
        val s = session(season = 8, episode = 6, fileId = 6, playlist = listOf(e6), details = details)

        assertNull(NextEpisodeResolver.resolveNext(s))
    }

    @Test
    fun resolveNext_skipsSpecialsAndEmptySeasons() {
        val e10 = episodeItem(fileId = 10, season = 1, episode = 10)
        val details = tvDetails(
            listOf(
                TmdbSeason(seasonNumber = 0, episodeCount = 50),
                TmdbSeason(seasonNumber = 1, episodeCount = 10),
                TmdbSeason(seasonNumber = 2, episodeCount = 0),
                TmdbSeason(seasonNumber = 3, episodeCount = 8)
            )
        )
        val s = session(season = 1, episode = 10, fileId = 10, playlist = listOf(e10), details = details)

        assertEquals(NextEpisodeTarget.AutoplayNext(season = 3, episode = 1), NextEpisodeResolver.resolveNext(s))
    }

    @Test
    fun resolveNext_returnsNullForMovies() {
        val s = session(mediaType = "movie", season = 0, episode = 0)
        assertNull(NextEpisodeResolver.resolveNext(s))
    }

    @Test
    fun nextEpisodeInTmdb_respectsLastEpisodeToAirAndWatchedSet() {
        val details = TmdbDetails(
            id = 1399,
            name = "Dexter: Resurrection",
            seasons = listOf(TmdbSeason(seasonNumber = 1, episodeCount = 10)),
            lastEpisodeToAir = TmdbEpisode(seasonNumber = 1, episodeNumber = 8, airDate = "2026-12-20")
        )
        assertNull(
            NextEpisodeResolver.nextEpisodeInTmdb(
                details = details,
                season = 1,
                episode = 8,
                todayIso = "2026-12-28"
            )
        )
        assertEquals(
            1 to 8,
            NextEpisodeResolver.nextEpisodeInTmdb(
                details = details,
                season = 1,
                episode = 1,
                watchedEpisodes = (1..7).map { 1 to it }.toSet(),
                todayIso = "2026-12-28"
            )
        )
    }
}
