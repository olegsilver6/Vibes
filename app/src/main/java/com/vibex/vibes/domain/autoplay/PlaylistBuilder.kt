package com.vibex.vibes.domain.autoplay

import com.vibex.vibes.data.tmdb.TmdbClient
import com.vibex.vibes.data.tmdb.TmdbDetails
import com.vibex.vibes.torrserver.TorrServerClient
import com.vibex.vibes.torrserver.TorrentFileStat
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

internal class PlaylistBuilder(
    private val tmdbClient: TmdbClient,
    private val torrServerClient: TorrServerClient,
    private val proxyUrlProvider: suspend () -> String
) {
    fun mapExternalSubtitles(subFiles: List<TorrentFileStat>, hash: String): List<ExternalSubtitle> =
        subFiles.map { sf ->
            val label = EpisodeFileMatcher.subtitleLabel(sf.path)
            ExternalSubtitle(
                label = label,
                url = torrServerClient.playUrl(sf.path, hash, sf.id),
                lang = TrackSelector.detectLang(null, label)
            )
        }

    suspend fun buildPlaylist(
        details: TmdbDetails,
        files: List<TorrentFileStat>,
        hash: String,
        fallbackSeason: Int = 1
    ): List<EpisodePlaylistItem> {
        if (!details.isTv) return emptyList()
        val videos = EpisodeFileMatcher.videoFiles(files)
        val parsedVideos = videos.mapIndexed { idx, vf ->
            vf to (EpisodeFileMatcher.parseEpisodeFromPath(vf.path, fallbackSeason = fallbackSeason)
                ?: ParsedEpisode(fallbackSeason, idx + 1))
        }
        val distinctSeasons = parsedVideos.map { it.second.season }.distinct()
        val proxyUrl = proxyUrlProvider()
        val seasonsData = coroutineScope {
            distinctSeasons.map { seasonNum ->
                async {
                    val sd = tmdbClient.seasonDetails(details.id, seasonNum)
                    seasonNum to sd?.episodes?.associate {
                        it.episodeNumber to (it.name to it.stillPath?.let { p ->
                            tmdbClient.imageUrlSync(p, "w500", proxyUrl)
                        })
                    }.orEmpty()
                }
            }.awaitAll().toMap()
        }

        val subIndex = EpisodeFileMatcher.buildSubtitleIndex(files, fallbackSeason = fallbackSeason)
        return parsedVideos.map { (vf, parsed) ->
            val seasonMap = seasonsData[parsed.season].orEmpty()
            val meta = seasonMap[parsed.episode]
            val fallbackTitle = EpisodeFileMatcher.baseName(vf.path)
                .replace(RE_DOT_UNDERSCORE, " ")
                .trim()
                .ifBlank { "Серия ${parsed.episode}" }
            val extSubs = mapExternalSubtitles(
                subFiles = subIndex.matchForEpisode(
                    targetVideo = vf,
                    season = parsed.season,
                    episode = parsed.episode
                ),
                hash = hash
            )
            val item = EpisodePlaylistItem(
                season = parsed.season,
                episode = parsed.episode,
                title = meta?.first?.ifBlank { fallbackTitle } ?: fallbackTitle,
                fileId = vf.id,
                path = vf.path,
                streamUrl = torrServerClient.playUrl(vf.path, hash, vf.id),
                stillUrl = meta?.second,
                externalSubtitles = extSubs
            )
            item to EpisodeFileMatcher.naturalKey(vf.path).lowercase()
        }.sortedWith(compareBy({ it.first.season }, { it.first.episode }, { it.second }))
            .map { it.first }
    }

    companion object {
        private val RE_DOT_UNDERSCORE = Regex("[._]+")
    }
}
