package com.vibex.vibes.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchHistoryDao {
    @Query("SELECT * FROM watch_history ORDER BY updatedAt DESC LIMIT 50")
    fun observeAll(): Flow<List<WatchHistoryEntity>>

    @Query("SELECT * FROM watch_history WHERE positionMs > 0 OR lastSeason > 0 ORDER BY updatedAt DESC LIMIT 20")
    fun observeContinueWatching(): Flow<List<WatchHistoryEntity>>

    @Query("SELECT * FROM watch_history WHERE mediaKey = :mediaKey LIMIT 1")
    suspend fun getByKey(mediaKey: String): WatchHistoryEntity?

    @Query("SELECT * FROM watch_history WHERE mediaKey = :mediaKey LIMIT 1")
    fun observeByKey(mediaKey: String): Flow<WatchHistoryEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: WatchHistoryEntity)

    @Query("DELETE FROM watch_history WHERE mediaKey = :mediaKey")
    suspend fun delete(mediaKey: String)

    @Query("DELETE FROM watch_history")
    suspend fun clearAll()
}

@Dao
interface EpisodeProgressDao {
    @Query("SELECT * FROM episode_progress WHERE mediaKey = :mediaKey ORDER BY season ASC, episode ASC")
    fun observeForShow(mediaKey: String): Flow<List<EpisodeProgressEntity>>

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
