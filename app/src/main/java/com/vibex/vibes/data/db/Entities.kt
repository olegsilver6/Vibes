package com.vibex.vibes.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "watch_history",
    indices = [Index(value = ["updatedAt"])]
)
data class WatchHistoryEntity(
    @PrimaryKey val mediaKey: String,
    val tmdbId: Int,
    val mediaType: String,
    val title: String,
    val originalTitle: String,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val year: String = "",
    val rating: Double = 0.0,
    val lastSeason: Int = 0,
    val lastEpisode: Int = 0,
    val episodeTitle: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val progressPercent: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
    val lastTorrentTitle: String? = null,
    val lastTorrentLink: String? = null,
    val lastTorrentDetails: String? = null,
    val lastTorrentHash: String? = null,
    val lastFileId: Int = 0,
    val lastFilePath: String? = null,
    val preferredAudioLang: String? = null,
    val preferredAudioVoice: String? = null,
    val preferredSubLang: String? = null,
    val preferredSubKind: String? = null,
    val preferredSubLabel: String? = null,
    val subtitlesEnabled: Boolean = false,
    val manualIntroDurationMs: Long = 0L,
    val manualIntroStartMs: Long = -1L
)

@Entity(
    tableName = "episode_progress",
    primaryKeys = ["mediaKey", "season", "episode"],
    indices = [Index(value = ["mediaKey", "updatedAt"])]
)
data class EpisodeProgressEntity(
    val mediaKey: String,
    val season: Int,
    val episode: Int,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val progressPercent: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "favorites",
    indices = [Index(value = ["addedAt"])]
)
data class FavoriteEntity(
    @PrimaryKey val mediaKey: String,
    val tmdbId: Int,
    val mediaType: String,
    val title: String,
    val originalTitle: String,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val year: String = "",
    val rating: Double = 0.0,
    val overview: String = "",
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "search_history",
    indices = [Index(value = ["timestamp"])]
)
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val timestamp: Long = System.currentTimeMillis()
)
