package com.vibex.vibes.torrserver

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

sealed interface TorrServerState {
    data object Stopped : TorrServerState
    data object Starting : TorrServerState
    data class Running(val version: String) : TorrServerState
    data class Error(val message: String) : TorrServerState
}

@Serializable
data class TorrentFileStat(
    val id: Int = 0,
    val path: String = "",
    val length: Long = 0
)

@Serializable
data class TorrentStatus(
    val hash: String = "",
    val title: String = "",
    val poster: String = "",
    val stat: Int = 0,
    @SerialName("stat_string") val statString: String = "",
    @SerialName("torrent_size") val torrentSize: Long = 0,
    @SerialName("loaded_size") val loadedSize: Long = 0,
    @SerialName("preload_size") val preloadSize: Long = 0,
    @SerialName("preloaded_bytes") val preloadedBytes: Long = 0,
    @SerialName("download_speed") val downloadSpeed: Double = 0.0,
    @SerialName("upload_speed") val uploadSpeed: Double = 0.0,
    @SerialName("active_peers") val activePeers: Int = 0,
    @SerialName("total_peers") val totalPeers: Int = 0,
    @SerialName("pending_peers") val pendingPeers: Int = 0,
    val timestamp: Long = 0L,
    @SerialName("file_stats") val fileStats: List<TorrentFileStat> = emptyList()
)
