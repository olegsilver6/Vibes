package com.vibex.vibes.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.vibex.vibes.domain.autoplay.PlaybackCompletion
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchHistoryDao {
    @Query("SELECT * FROM watch_history ORDER BY updatedAt DESC LIMIT 50")
    fun observeAll(): Flow<List<WatchHistoryEntity>>

    @Query(
        """
        SELECT * FROM watch_history
        WHERE (mediaType != 'tv' AND progressPercent < :watchedPercent AND positionMs >= CASE
                   WHEN durationMs > 0 THEN MAX(1000, MAX((durationMs + 99) / 100, MIN(:minStartMs, (durationMs * 5) / 100)))
                   ELSE :minStartMs
               END)
           OR (mediaType = 'tv' AND (positionMs > 0 OR lastSeason > 0))
        ORDER BY updatedAt DESC
        LIMIT 30
        """
    )
    fun observeContinueWatching(
        watchedPercent: Int = PlaybackCompletion.MOVIE_WATCHED_PERCENT,
        minStartMs: Long = PlaybackCompletion.MIN_CONTINUE_START_MS
    ): Flow<List<WatchHistoryEntity>>

    @Query("SELECT * FROM watch_history WHERE mediaKey = :mediaKey LIMIT 1")
    suspend fun getByKey(mediaKey: String): WatchHistoryEntity?

    @Query("SELECT * FROM watch_history WHERE mediaKey = :mediaKey LIMIT 1")
    fun observeByKey(mediaKey: String): Flow<WatchHistoryEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: WatchHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(entity: WatchHistoryEntity): Long

    @Query(
        """
        UPDATE watch_history SET
            title = :title,
            posterPath = :posterPath,
            backdropPath = :backdropPath,
            lastSeason = :lastSeason,
            lastEpisode = :lastEpisode,
            episodeTitle = :episodeTitle,
            lastTorrentTitle = :lastTorrentTitle,
            lastTorrentLink = :lastTorrentLink,
            lastTorrentDetails = :lastTorrentDetails,
            lastTorrentHash = :lastTorrentHash,
            lastFileId = :lastFileId,
            lastFilePath = :lastFilePath,
            updatedAt = :updatedAt
        WHERE mediaKey = :mediaKey
        """
    )
    suspend fun updateLaunchInfo(
        mediaKey: String,
        title: String,
        posterPath: String?,
        backdropPath: String?,
        lastSeason: Int,
        lastEpisode: Int,
        episodeTitle: String,
        lastTorrentTitle: String?,
        lastTorrentLink: String?,
        lastTorrentDetails: String?,
        lastTorrentHash: String?,
        lastFileId: Int,
        lastFilePath: String?,
        updatedAt: Long
    )

    @Query(
        """
        UPDATE watch_history SET
            lastSeason = :lastSeason,
            lastEpisode = :lastEpisode,
            episodeTitle = :episodeTitle,
            positionMs = :positionMs,
            durationMs = :durationMs,
            progressPercent = :progressPercent,
            lastTorrentTitle = :lastTorrentTitle,
            lastTorrentLink = :lastTorrentLink,
            lastTorrentDetails = :lastTorrentDetails,
            lastTorrentHash = :lastTorrentHash,
            lastFileId = :lastFileId,
            lastFilePath = :lastFilePath,
            updatedAt = :updatedAt
        WHERE mediaKey = :mediaKey
        """
    )
    suspend fun updatePlaybackProgress(
        mediaKey: String,
        lastSeason: Int,
        lastEpisode: Int,
        episodeTitle: String,
        positionMs: Long,
        durationMs: Long,
        progressPercent: Int,
        lastTorrentTitle: String?,
        lastTorrentLink: String?,
        lastTorrentDetails: String?,
        lastTorrentHash: String?,
        lastFileId: Int,
        lastFilePath: String?,
        updatedAt: Long
    )

    @Query(
        """
        UPDATE watch_history SET
            preferredAudioLang = :audioLang,
            preferredAudioVoice = :audioVoice,
            updatedAt = :updatedAt
        WHERE mediaKey = :mediaKey
        """
    )
    suspend fun updateAudioPreference(
        mediaKey: String,
        audioLang: String?,
        audioVoice: String?,
        updatedAt: Long
    )

    @Query(
        """
        UPDATE watch_history SET
            subtitlesEnabled = :subtitlesEnabled,
            preferredSubLang = COALESCE(:subLang, preferredSubLang),
            preferredSubKind = COALESCE(:subKind, preferredSubKind),
            preferredSubLabel = COALESCE(:subLabel, preferredSubLabel),
            updatedAt = :updatedAt
        WHERE mediaKey = :mediaKey
        """
    )
    suspend fun updateSubtitlePreference(
        mediaKey: String,
        subtitlesEnabled: Boolean,
        subLang: String?,
        subKind: String?,
        subLabel: String?,
        updatedAt: Long
    )

    @Query(
        """
        UPDATE watch_history SET
            manualIntroDurationMs = :durationMs,
            manualIntroStartMs = :startMs,
            updatedAt = :updatedAt
        WHERE mediaKey = :mediaKey
        """
    )
    suspend fun updateManualIntro(
        mediaKey: String,
        durationMs: Long,
        startMs: Long,
        updatedAt: Long
    )

    @Query(
        """
        UPDATE watch_history SET
            lastTorrentTitle = NULL,
            lastTorrentLink = NULL,
            lastTorrentDetails = NULL,
            lastTorrentHash = NULL,
            lastFileId = 0,
            lastFilePath = NULL
        WHERE mediaKey = :mediaKey
          AND ((:hash != '' AND LOWER(COALESCE(lastTorrentHash, '')) = LOWER(:hash))
               OR (:link != '' AND lastTorrentLink = :link))
        """
    )
    suspend fun clearFailedTorrent(mediaKey: String, hash: String, link: String)

    @Transaction
    suspend fun upsertLaunchInfo(seed: WatchHistoryEntity) {
        if (insertIfAbsent(seed) == -1L) {
            updateLaunchInfo(
                mediaKey = seed.mediaKey,
                title = seed.title,
                posterPath = seed.posterPath,
                backdropPath = seed.backdropPath,
                lastSeason = seed.lastSeason,
                lastEpisode = seed.lastEpisode,
                episodeTitle = seed.episodeTitle,
                lastTorrentTitle = seed.lastTorrentTitle,
                lastTorrentLink = seed.lastTorrentLink,
                lastTorrentDetails = seed.lastTorrentDetails,
                lastTorrentHash = seed.lastTorrentHash,
                lastFileId = seed.lastFileId,
                lastFilePath = seed.lastFilePath,
                updatedAt = seed.updatedAt
            )
        }
    }

    @Transaction
    suspend fun upsertPlaybackProgress(seed: WatchHistoryEntity) {
        if (insertIfAbsent(seed) == -1L) {
            updatePlaybackProgress(
                mediaKey = seed.mediaKey,
                lastSeason = seed.lastSeason,
                lastEpisode = seed.lastEpisode,
                episodeTitle = seed.episodeTitle,
                positionMs = seed.positionMs,
                durationMs = seed.durationMs,
                progressPercent = seed.progressPercent,
                lastTorrentTitle = seed.lastTorrentTitle,
                lastTorrentLink = seed.lastTorrentLink,
                lastTorrentDetails = seed.lastTorrentDetails,
                lastTorrentHash = seed.lastTorrentHash,
                lastFileId = seed.lastFileId,
                lastFilePath = seed.lastFilePath,
                updatedAt = seed.updatedAt
            )
        }
    }

    @Transaction
    suspend fun upsertManualIntro(seed: WatchHistoryEntity) {
        if (insertIfAbsent(seed) == -1L) {
            updateManualIntro(
                mediaKey = seed.mediaKey,
                durationMs = seed.manualIntroDurationMs,
                startMs = seed.manualIntroStartMs,
                updatedAt = seed.updatedAt
            )
        }
    }

    @Query("DELETE FROM watch_history WHERE mediaKey = :mediaKey")
    suspend fun delete(mediaKey: String)

    @Query("DELETE FROM watch_history")
    suspend fun clearAll()
}

@Dao
interface EpisodeProgressDao {
    @Query("SELECT * FROM episode_progress WHERE mediaKey = :mediaKey ORDER BY season ASC, episode ASC")
    fun observeForShow(mediaKey: String): Flow<List<EpisodeProgressEntity>>

    @Query("SELECT * FROM episode_progress WHERE mediaKey IN (:mediaKeys) AND progressPercent >= :watchedPercent")
    fun observeWatchedForShows(mediaKeys: List<String>, watchedPercent: Int): Flow<List<EpisodeProgressEntity>>

    @Query("SELECT * FROM episode_progress WHERE mediaKey = :mediaKey ORDER BY season ASC, episode ASC")
    suspend fun getForShow(mediaKey: String): List<EpisodeProgressEntity>

    @Query("SELECT * FROM episode_progress WHERE mediaKey = :mediaKey ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getLastWatched(mediaKey: String): EpisodeProgressEntity?

    @Query("SELECT * FROM episode_progress WHERE mediaKey = :mediaKey AND season = :season AND episode = :episode LIMIT 1")
    suspend fun getEpisode(mediaKey: String, season: Int, episode: Int): EpisodeProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: EpisodeProgressEntity)

    @Query("DELETE FROM episode_progress WHERE mediaKey = :mediaKey")
    suspend fun deleteForShow(mediaKey: String)

    @Query("DELETE FROM episode_progress")
    suspend fun clearAll()
}

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<FavoriteEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE mediaKey = :mediaKey)")
    fun observeIsFavorite(mediaKey: String): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE mediaKey = :mediaKey)")
    suspend fun isFavorite(mediaKey: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE mediaKey = :mediaKey")
    suspend fun delete(mediaKey: String)
}

@Dao
interface SearchHistoryDao {
    @Query("SELECT * FROM search_history ORDER BY timestamp DESC LIMIT 12")
    fun observeRecent(): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE query = :query")
    suspend fun delete(query: String)

    @Query("DELETE FROM search_history")
    suspend fun clearAll()
}
