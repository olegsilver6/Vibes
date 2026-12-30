package com.vibex.vibes.domain.autoplay

import android.util.Log
import com.vibex.vibes.data.db.EpisodeProgressDao
import com.vibex.vibes.data.db.EpisodeProgressEntity
import com.vibex.vibes.data.db.WatchHistoryDao
import com.vibex.vibes.data.jacred.FfStream
import com.vibex.vibes.data.tmdb.TmdbClient
import com.vibex.vibes.data.tmdb.TmdbDetails
import com.vibex.vibes.torrserver.TorrServerClient
import com.vibex.vibes.torrserver.TorrentFileStat
import com.vibex.vibes.ui.util.FormatUtils
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.math.min

internal data class CandidateSource(
    val title: String,
    val link: String,
    val details: String?,
    val ffprobe: List<FfStream>?,
    val note: String? = null,
    val fromHistory: Boolean = false,
    val fallbackHash: String? = null,
    val preferredFileId: Int = 0,
    val preferredFilePath: String? = null
)

internal class TorrentSessionOpener(
    private val torrServerClient: TorrServerClient,
    private val tmdbClient: TmdbClient,
    private val historyDao: WatchHistoryDao,
    private val episodeProgressDao: EpisodeProgressDao,
    private val playlistBuilder: PlaylistBuilder
) {
    suspend fun tryOpenSource(
        details: TmdbDetails,
        source: CandidateSource,
        season: Int,
        episode: Int,
        episodeTitle: String,
        restartFromBeginning: Boolean,
        onHash: (String) -> Unit,
        onEmit: suspend (LaunchState) -> Unit,
        overrideStartPositionMs: Long? = null,
        onFailReason: ((String) -> Unit)? = null,
        connectStatusMessage: String? = null
    ): PlaybackSession? {
        onEmit(LaunchState.ConnectingTorrent(source.title, connectStatusMessage))
        val posterUrl = tmdbClient.imageUrl(details.posterPath, "w342").orEmpty()
        var added = torrServerClient.addTorrent(
            link = source.link,
            title = source.title,
            poster = posterUrl,
            category = details.mediaType
        )
        if (added == null && !source.fallbackHash.isNullOrBlank()) {
            val hashMagnet = "magnet:?xt=urn:btih:${source.fallbackHash}"
            if (hashMagnet != source.link) {
                added = torrServerClient.addTorrent(
                    link = hashMagnet,
                    title = source.title,
                    poster = posterUrl,
                    category = details.mediaType
                )
            }
        }
        if (added == null) {
            runCatching { Log.w(TAG, "addTorrent returned null for '${source.title}'") }
            onFailReason?.invoke("Раздача не отвечает")
            return null
        }
        val hash = added.hash.takeIf { it.isNotBlank() } ?: run {
            onFailReason?.invoke("Раздача не отвечает")
            return null
        }
        onHash(hash)
        runCatching { Log.i(TAG, "addTorrent ok: hash=$hash initialFiles=${added.fileStats.size} title='${source.title}'") }

        // Poll for file_stats: fast 300ms for first 3s, then 700ms (~25s total)
        var files: List<TorrentFileStat> = added.fileStats
        if (files.isEmpty()) {
            repeat(42) { attempt ->
                currentCoroutineContext().ensureActive()
                delay(if (attempt < 10) 300L else 700L)
                val status = torrServerClient.getTorrent(hash)
                if (status != null) {
                    if (status.fileStats.isNotEmpty()) {
                        files = status.fileStats
                        return@repeat
                    }
                    if (status.activePeers > 0 || status.totalPeers > 0) {
                        onEmit(
                            LaunchState.ConnectingTorrent(
                                "${source.title}\nПиры: ${status.activePeers}/${status.totalPeers}",
                                connectStatusMessage
                            )
                        )
                    }
                }
            }
        }
        if (files.isEmpty()) {
            runCatching { Log.w(TAG, "No file_stats received for hash=$hash within 25s") }
            onFailReason?.invoke("Раздача не отвечает")
            return null
        }

        val preferredMatch = source.preferredFilePath?.takeIf { it.isNotBlank() }?.let { path ->
            files.firstOrNull { it.path == path }
        } ?: source.preferredFileId.takeIf { it > 0 }?.let { fid ->
            files.firstOrNull { it.id == fid }
        }
        val target = preferredMatch ?: if (details.isTv) {
            EpisodeFileMatcher.selectEpisodeFile(files, season, episode) ?: run {
                runCatching { Log.w(TAG, "Episode not matched in hash=$hash (files=${files.size}, S${season}E${episode})") }
                onFailReason?.invoke("В выбранном источнике не найдена серия (${FormatUtils.episodeCode(season, episode)})")
                return null
            }
        } else {
            val movieMatch = EpisodeFileMatcher.selectMovieFileForDetails(
                files = files,
                title = details.displayTitle,
                originalTitle = details.displayOriginalTitle,
                year = details.year
            )
            if (movieMatch == null || !movieMatch.confident) {
                runCatching { Log.w(TAG, "Movie not confidently matched in hash=$hash (files=${files.size}, '${details.displayTitle}')") }
                onFailReason?.invoke("В выбранном источнике не найден нужный фильм")
                return null
            }
            movieMatch.file
        }
        runCatching { Log.i(TAG, "Matched target file id=${target.id} path='${target.path}' (${files.size} files)") }

        val preloadUrl = torrServerClient.preloadUrl(target.path, hash, target.id)
        val statUrl = torrServerClient.statUrl(target.path, hash, target.id)
        val playUrl = torrServerClient.playUrl(target.path, hash, target.id)

        val (buffered, playlist) = coroutineScope {
            val playlistDeferred = async {
                playlistBuilder.buildPlaylist(details, files, hash, fallbackSeason = season.coerceAtLeast(1))
            }
            val ok = preloadTorrent(hash, source.title, preloadUrl, statUrl, onEmit)
            if (!ok) {
                playlistDeferred.cancel()
                return@coroutineScope false to emptyList()
            }
            true to playlistDeferred.await()
        }
        if (!buffered) {
            runCatching { Log.w(TAG, "preloadTorrent timed out for hash=$hash") }
            onFailReason?.invoke("Раздача не отвечает")
            return null
        }

        val extSubs = playlistBuilder.mapExternalSubtitles(
            subFiles = EpisodeFileMatcher.findExternalSubtitles(
                files = files,
                targetVideo = target,
                isSerial = details.isTv,
                targetSeason = season,
                targetEpisode = episode
            ),
            hash = hash
        )

        val startPos = overrideStartPositionMs?.coerceAtLeast(0L)
            ?: resolveStartPosition(details, season, episode, restartFromBeginning)
        val resolvedEpTitle = episodeTitle.ifBlank {
            playlist.firstOrNull { it.season == season && it.episode == episode }?.title.orEmpty()
        }

        return PlaybackSession(
            mediaKey = details.mediaKey,
            tmdbId = details.id,
            mediaType = details.mediaType,
            title = details.displayTitle,
            originalTitle = details.displayOriginalTitle,
            posterPath = details.posterPath,
            backdropPath = details.backdropPath,
            year = details.year,
            rating = details.voteAverage,
            torrentHash = hash,
            torrentTitle = source.title,
            torrentLink = source.link,
            torrentDetails = source.details,
            fileId = target.id,
            filePath = target.path,
            streamUrl = playUrl,
            statUrl = statUrl,
            externalSubtitles = extSubs,
            ffprobe = source.ffprobe,
            startPositionMs = startPos,
            season = season,
            episode = episode,
            episodeTitle = resolvedEpTitle,
            playlist = playlist,
            note = source.note
        )
    }

    private suspend fun preloadTorrent(
        hash: String,
        title: String,
        preloadUrl: String,
        statUrl: String,
        onEmit: suspend (LaunchState) -> Unit
    ): Boolean = coroutineScope {
        val initialStatus = torrServerClient.fetchStat(statUrl) ?: torrServerClient.getTorrent(hash)
        if (initialStatus != null && isPreloadSatisfied(initialStatus.preloadedBytes, initialStatus.preloadSize)) {
            runCatching {
                Log.i(TAG, "Preload satisfied immediately for hash=$hash (pb=${initialStatus.preloadedBytes}, ps=${initialStatus.preloadSize})")
            }
            return@coroutineScope true
        }
        // If stat wasn't available yet and TorrServer has PreloadCache == 0, don't block playback forever
        if (initialStatus == null) {
            runCatching { Log.i(TAG, "No initial stat for hash=$hash, checking preload asynchronously") }
        }

        val preloadJob = launch {
            torrServerClient.triggerPreload(preloadUrl)
        }

        try {
            var lastBytes = initialStatus?.preloadedBytes ?: 0L
            var lastChange = System.currentTimeMillis()
            val stallTimeoutMs = 25_000L

            while (true) {
                currentCoroutineContext().ensureActive()
                val status = torrServerClient.fetchStat(statUrl) ?: torrServerClient.getTorrent(hash)
                if (status != null) {
                    val pb = status.preloadedBytes
                    val ps = status.preloadSize
                    if (isPreloadSatisfied(pb, ps)) {
                        runCatching { Log.i(TAG, "Preload ready for hash=$hash (pb=$pb, ps=$ps)") }
                        return@coroutineScope true
                    }
                    val pct = if (ps > 0L) min(1f, pb.toFloat() / ps.toFloat()) else 0f
                    if (pb > lastBytes) {
                        lastBytes = pb
                        lastChange = System.currentTimeMillis()
                    }
                    val speedMbps = status.downloadSpeed * 8.0 / 1_000_000.0
                    onEmit(
                        LaunchState.Buffering(
                            title = title,
                            progress = pct,
                            speedMbps = speedMbps,
                            activePeers = status.activePeers,
                            totalPeers = status.totalPeers
                        )
                    )
                }

                if (preloadJob.isCompleted) {
                    runCatching { Log.i(TAG, "Preload request completed for hash=$hash — launching stream") }
                    return@coroutineScope true
                }

                if (System.currentTimeMillis() - lastChange > stallTimeoutMs) {
                    return@coroutineScope false
                }
                delay(700)
            }
            @Suppress("UNREACHABLE_CODE")
            false
        } finally {
            preloadJob.cancel()
        }
    }

    private suspend fun resolveStartPosition(
        details: TmdbDetails,
        season: Int,
        episode: Int,
        restart: Boolean
    ): Long {
        if (restart) return 0L
        return if (details.isTv) {
            val ep: EpisodeProgressEntity? = episodeProgressDao.getEpisode(details.mediaKey, season, episode)
            if (ep != null && ep.progressPercent in 1..PlaybackCompletion.UNWATCHED_MAX_PERCENT) {
                ep.positionMs
            } else {
                val h = historyDao.getByKey(details.mediaKey)
                if (h != null && h.lastSeason == season && h.lastEpisode == episode && h.progressPercent in 1..PlaybackCompletion.UNWATCHED_MAX_PERCENT) {
                    h.positionMs
                } else 0L
            }
        } else {
            val h = historyDao.getByKey(details.mediaKey)
            if (h != null && h.progressPercent in 1..PlaybackCompletion.UNWATCHED_MAX_PERCENT) h.positionMs else 0L
        }
    }

    companion object {
        private const val TAG = "AutoplayOrchestrator"
        private const val MIN_PRELOAD_READY_BYTES = 8L * 1024L * 1024L

        internal fun isPreloadSatisfied(preloadedBytes: Long, preloadSize: Long): Boolean {
            if (preloadSize <= 0L) return true
            if (preloadedBytes >= MIN_PRELOAD_READY_BYTES) return true
            return preloadedBytes.toFloat() / preloadSize.toFloat() >= 0.90f
        }
    }
}
