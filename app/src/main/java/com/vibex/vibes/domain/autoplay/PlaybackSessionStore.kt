package com.vibex.vibes.domain.autoplay

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Thread-safe in-memory holder for the active playback session passed from Details/Home to Player
 * without Intent/Bundle parcel size limits.
 */
class PlaybackSessionStore {
    private val _session = MutableStateFlow<PlaybackSession?>(null)
    val session: StateFlow<PlaybackSession?> = _session.asStateFlow()

    fun current(): PlaybackSession? = _session.value

    fun set(session: PlaybackSession) {
        _session.value = session
    }

    fun clear() {
        _session.value = null
    }
}
