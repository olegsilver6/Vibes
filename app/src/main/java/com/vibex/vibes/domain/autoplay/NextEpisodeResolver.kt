package com.vibex.vibes.domain.autoplay

import com.vibex.vibes.data.tmdb.TmdbDetails

sealed interface NextEpisodeTarget {
    val season: Int
    val episode: Int

    /** Next episode is already present as a file in the current torrent playlist. */
    data class InPlaylist(val item: EpisodePlaylistItem) : NextEpisodeTarget {
        override val season: Int get() = item.season
        override val episode: Int get() = item.episode
    }

    /** Next episode is outside the current torrent (e.g., next season S03E01 or missing episode of an incomplete pack). */
    data class AutoplayNext(
        override val season: Int,
        override val episode: Int
    ) : NextEpisodeTarget
}

object NextEpisodeResolver {
    fun nextEpisodeInTmdb(
        details: TmdbDetails?,
        season: Int,
        episode: Int,
        watchedEpisodes: Set<Pair<Int, Int>> = emptySet(),
        todayIso: String = ContinueWatchingResolver.currentIsoDate()
    ): Pair<Int, Int>? =
        ContinueWatchingResolver.findNextAiredUnwatchedEpisode(
            airStatus = details?.toTvAirStatus(),
            afterSeason = season,
            afterEpisode = episode,
            watchedEpisodes = watchedEpisodes,
            todayIso = todayIso
        )

    fun resolveNext(session: PlaybackSession?): NextEpisodeTarget? {
        if (session == null || session.mediaType != "tv" || session.season <= 0 || session.episode <= 0) {
            return null
        }
        if (session.playlist.isNotEmpty()) {
            val byFileId = session.playlist.indexOfFirst { it.fileId == session.fileId }
            val idx = if (byFileId >= 0) {
                byFileId
            } else {
                session.playlist.indexOfFirst { it.season == session.season && it.episode == session.episode }
            }
            if (idx >= 0 && idx + 1 < session.playlist.size) {
                return NextEpisodeTarget.InPlaylist(session.playlist[idx + 1])
            }
        }
        val (nextSeason, nextEp) = nextEpisodeInTmdb(
            details = session.tmdbDetails,
            season = session.season,
            episode = session.episode
        ) ?: return null
        return NextEpisodeTarget.AutoplayNext(season = nextSeason, episode = nextEp)
    }
}
