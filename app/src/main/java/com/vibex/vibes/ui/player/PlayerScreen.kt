package com.vibex.vibes.ui.player

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.util.Log
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.vibex.vibes.VibesApp
import com.vibex.vibes.data.settings.AudioPreference
import com.vibex.vibes.data.settings.SubtitleColor
import com.vibex.vibes.data.settings.SubtitleSize
import com.vibex.vibes.data.skip.SkipSegment
import com.vibex.vibes.data.skip.SkipSegmentType
import com.vibex.vibes.domain.autoplay.EpisodePlaylistItem
import com.vibex.vibes.domain.autoplay.ManualIntroCandidate
import com.vibex.vibes.domain.autoplay.ManualIntroPref
import com.vibex.vibes.domain.autoplay.ManualIntroTracker
import com.vibex.vibes.domain.autoplay.MediaTrackCandidate
import com.vibex.vibes.domain.autoplay.NextEpisodeTarget
import com.vibex.vibes.domain.autoplay.PlaybackSession
import com.vibex.vibes.domain.autoplay.TrackSelector
import com.vibex.vibes.ui.components.GlassActionButton
import com.vibex.vibes.ui.components.GlassDrawerTint
import com.vibex.vibes.ui.components.GlassSurfaceTint
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.theme.opticalButtonText
import com.vibex.vibes.ui.util.FormatUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class OsdFocusTarget { SEEK_BAR, AUDIO, SUBTITLES, EPISODES }

internal fun shouldKeepPlayerScreenOn(
    isPlaying: Boolean,
    isBuffering: Boolean,
    playWhenReady: Boolean,
    hasFallback: Boolean,
    hasTerminalError: Boolean
): Boolean = !hasTerminalError && (isPlaying || (isBuffering && playWhenReady) || hasFallback)

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    initialSession: PlaybackSession,
    onExit: () -> Unit,
    onOpenPicker: ((season: Int, episode: Int) -> Unit)? = null,
    vm: PlayerViewModel = viewModel()
) {
    val context = LocalContext.current
    val session by vm.session.collectAsState()
    val settings by vm.settings.collectAsState()
    val prefLoaded by vm.prefLoaded.collectAsState()
    val skipSegments by vm.skipSegments.collectAsState()
    val skipLookupCompleted by vm.skipLookupCompleted.collectAsState()
    val manualIntro by vm.manualIntro.collectAsState()
    val activeSession = session ?: initialSession
    val isManualIntroEligible = activeSession.mediaType == "tv" &&
        skipLookupCompleted &&
        skipSegments.none { it.type == SkipSegmentType.INTRO }

    var osdVisible by remember { mutableStateOf(false) }
    var osdTick by remember { mutableIntStateOf(0) }
    var drawer by remember { mutableStateOf(PlayerDrawer.NONE) }
    var osdFocusTarget by remember { mutableStateOf(OsdFocusTarget.SEEK_BAR) }
    var consumeNextCenterUp by remember { mutableStateOf(false) }
    var seekIndicator by remember { mutableStateOf<String?>(null) }
    var dismissedSkipStarts by remember { mutableStateOf(emptySet<Long>()) }
    var activeSkipSegment by remember { mutableStateOf<SkipSegment?>(null) }
    val currentDismissedSkips by androidx.compose.runtime.rememberUpdatedState(dismissedSkipStarts)
    var activeNextEpisodePrompt by remember { mutableStateOf(false) }
    var dismissedNextEpisode by remember { mutableStateOf(false) }
    val currentDismissedNextEp by androidx.compose.runtime.rememberUpdatedState(dismissedNextEpisode)
    val introTracker = remember { ManualIntroTracker() }
    var pendingIntroPrompt by remember { mutableStateOf<ManualIntroCandidate?>(null) }

    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var playWhenReady by remember { mutableStateOf(true) }
    val fallbackStatus by vm.fallbackStatus.collectAsState()
    val fallbackNotice by vm.fallbackNotice.collectAsState()
    val reconnectTrigger by vm.reconnectTrigger.collectAsState()
    val terminalError by vm.terminalError.collectAsState()
    val keepScreenOn = shouldKeepPlayerScreenOn(
        isPlaying = isPlaying,
        isBuffering = isBuffering,
        playWhenReady = playWhenReady,
        hasFallback = fallbackStatus != null,
        hasTerminalError = terminalError != null
    )
    val lifecycleOwner = LocalLifecycleOwner.current
    var readyPlayingTicks by remember { mutableIntStateOf(0) }
    var startSeekCheckedForUrl by remember { mutableStateOf("") }
    val errorPrimaryBtnFocus = remember { FocusRequester() }

    var audioTracks by remember { mutableStateOf<List<ExoTrackEntry>>(emptyList()) }
    var subtitleTracks by remember { mutableStateOf<List<ExoTrackEntry>>(emptyList()) }
    var autoTracksAppliedForFile by remember { mutableStateOf("") }

    val playerRootFocus = remember { FocusRequester() }
    val seekBarFocus = remember { FocusRequester() }
    val playPauseFocus = remember { FocusRequester() }
    val audioBtnFocus = remember { FocusRequester() }
    val subsBtnFocus = remember { FocusRequester() }
    val episodesBtnFocus = remember { FocusRequester() }
    val drawerFirstFocus = remember { FocusRequester() }

    LaunchedEffect(initialSession.torrentHash, initialSession.fileId) {
        vm.init(initialSession)
    }

    val exoPlayer = remember {
        val torrServerClient = (context.applicationContext as VibesApp).torrServerClient
        createVibesExoPlayer(context, torrServerClient.streamHttpClient)
    }

    fun applyAutoTracksIfReady(
        parsedAudio: List<ExoTrackEntry>,
        parsedSubs: List<ExoTrackEntry>,
        fileKey: String
    ) {
        if (!vm.prefLoaded.value || autoTracksAppliedForFile == fileKey) return
        if (parsedAudio.isEmpty() && parsedSubs.isEmpty()) return
        autoTracksAppliedForFile = fileKey
        ExoTrackMapper.applyAutoSelection(
            exoPlayer = exoPlayer,
            parsedAudio = parsedAudio,
            parsedSubs = parsedSubs,
            pref = vm.savedPref.value,
            preferOriginalAudio = vm.settings.value.audioPreference == AudioPreference.ORIGINAL
        )
    }

    LaunchedEffect(activeSession.streamUrl, reconnectTrigger) {
        readyPlayingTicks = 0
        startSeekCheckedForUrl = ""
        autoTracksAppliedForFile = ""
        dismissedSkipStarts = emptySet()
        activeSkipSegment = null
        activeNextEpisodePrompt = false
        dismissedNextEpisode = false
        pendingIntroPrompt = null
        introTracker.resetForEpisode()
        exoPlayer.setMediaItem(buildPlaybackMediaItem(activeSession))
        if (activeSession.startPositionMs > 0L) {
            exoPlayer.seekTo(activeSession.startPositionMs)
        }
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    LaunchedEffect(fallbackNotice) {
        if (fallbackNotice != null) {
            delay(3500)
            vm.clearFallbackNotice()
        }
    }

    LaunchedEffect(isManualIntroEligible, manualIntro) {
        if (!isManualIntroEligible || manualIntro != null) {
            pendingIntroPrompt = null
        }
    }

    LaunchedEffect(prefLoaded, activeSession.torrentHash, activeSession.fileId, audioTracks.size, subtitleTracks.size) {
        if (prefLoaded) {
            val fileKey = "${activeSession.torrentHash}:${activeSession.fileId}"
            applyAutoTracksIfReady(audioTracks, subtitleTracks, fileKey)
        }
    }

    // Focus routing whenever OSD or side drawer changes
    LaunchedEffect(osdVisible, drawer) {
        delay(50)
        when {
            drawer != PlayerDrawer.NONE -> runCatching { drawerFirstFocus.requestFocus() }
            osdVisible -> {
                val target = when (osdFocusTarget) {
                    OsdFocusTarget.AUDIO -> audioBtnFocus
                    OsdFocusTarget.SUBTITLES -> subsBtnFocus
                    OsdFocusTarget.EPISODES -> episodesBtnFocus
                    OsdFocusTarget.SEEK_BAR -> seekBarFocus
                }
                runCatching { target.requestFocus() }
                osdFocusTarget = OsdFocusTarget.SEEK_BAR
            }
            else -> runCatching { playerRootFocus.requestFocus() }
        }
    }

    fun switchToNextEpisodeNow(target: NextEpisodeTarget, markCurrentWatched: Boolean = true) {
        activeNextEpisodePrompt = false
        val curPos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val curDur = exoPlayer.duration.coerceAtLeast(0L)
        if (target is NextEpisodeTarget.AutoplayNext) {
            exoPlayer.stop()
        }
        vm.switchToNextTarget(
            target = target,
            currentPositionMs = curPos,
            currentDurationMs = curDur,
            markCurrentWatched = markCurrentWatched
        )
    }

    DisposableEffect(exoPlayer) {
        val analyticsListener = object : AnalyticsListener {
            override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long
            ) {
                Log.i("VibesPlayer", "Audio decoder initialized: $decoderName")
            }

            override fun onAudioInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: Format,
                decoderReuseEvaluation: DecoderReuseEvaluation?
            ) {
                Log.i(
                    "VibesPlayer",
                    "Audio input format: mime=${format.sampleMimeType} ch=${format.channelCount} rate=${format.sampleRate} lang=${format.language}"
                )
            }

            override fun onAudioTrackInitialized(
                eventTime: AnalyticsListener.EventTime,
                audioTrackConfig: AudioSink.AudioTrackConfig
            ) {
                Log.i(
                    "VibesPlayer",
                    "AudioTrack initialized: encoding=${audioTrackConfig.encoding} chConfig=${audioTrackConfig.channelConfig} sampleRate=${audioTrackConfig.sampleRate} offload=${audioTrackConfig.offload}"
                )
            }

            override fun onAudioSinkError(
                eventTime: AnalyticsListener.EventTime,
                audioSinkError: Exception
            ) {
                Log.e("VibesPlayer", "AudioSink error: ${audioSinkError.message}", audioSinkError)
            }
        }

        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (!playing) {
                    vm.saveProgress(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReadyNew: Boolean, reason: Int) {
                playWhenReady = playWhenReadyNew
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                val stateName = when (playbackState) {
                    Player.STATE_IDLE -> "IDLE"
                    Player.STATE_BUFFERING -> "BUFFERING"
                    Player.STATE_READY -> "READY"
                    Player.STATE_ENDED -> "ENDED"
                    else -> playbackState.toString()
                }
                val cur = vm.session.value ?: initialSession
                Log.i("VibesPlayer", "Playback state: $stateName (${cur.title} S${cur.season}E${cur.episode})")
                if (playbackState == Player.STATE_READY && startSeekCheckedForUrl != cur.streamUrl) {
                    startSeekCheckedForUrl = cur.streamUrl
                    val dur = exoPlayer.duration
                    if (cur.startPositionMs > 0L && dur > 0L && cur.startPositionMs >= dur - 3_000L) {
                        Log.i("VibesPlayer", "Saved startPositionMs=${cur.startPositionMs} exceeds duration=$dur — restarting from 0")
                        exoPlayer.seekTo(0L)
                    }
                    vm.fetchSkipSegmentsIfNeeded(cur, dur)
                }
                if (playbackState == Player.STATE_ENDED) {
                    val curPos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val curDur = exoPlayer.duration.coerceAtLeast(0L)
                    if (!vm.isPlaybackConfirmed() && cur.startPositionMs > 0L && curDur > 0L && cur.startPositionMs >= curDur - 3_000L) {
                        Log.i("VibesPlayer", "Ended immediately due to startPositionMs=${cur.startPositionMs} >= duration=$curDur — restarting from 0")
                        exoPlayer.seekTo(0L)
                        exoPlayer.playWhenReady = true
                        return
                    }
                    if (vm.isLaunchingNextEpisode()) return
                    val next = vm.nextEpisodeTarget()
                    if (next != null) {
                        switchToNextEpisodeNow(next, markCurrentWatched = true)
                    } else {
                        vm.saveProgress(curDur, curDur, forceCompleted = true)
                        vm.releaseTorrent()
                        onExit()
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e("VibesPlayer", "Player error: ${error.errorCodeName}: ${error.message}", error)
                readyPlayingTicks = 0
                val lastPos = exoPlayer.currentPosition.coerceAtLeast(0L)
                exoPlayer.stop()
                vm.handlePlaybackError(error.errorCodeName, lastPos)
            }

            override fun onTracksChanged(tracks: Tracks) {
                val curSession = vm.session.value ?: initialSession
                val parsed = ExoTrackMapper.parseTracks(tracks, curSession.ffprobe)
                audioTracks = parsed.audio
                subtitleTracks = parsed.subtitles
                val fileKey = "${curSession.torrentHash}:${curSession.fileId}"
                applyAutoTracksIfReady(parsed.audio, parsed.subtitles, fileKey)
            }
        }
        exoPlayer.addAnalyticsListener(analyticsListener)
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeAnalyticsListener(analyticsListener)
            exoPlayer.removeListener(listener)
            vm.saveProgress(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
            exoPlayer.release()
            vm.releaseTorrent()
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                if (exoPlayer.playWhenReady) {
                    exoPlayer.playWhenReady = false
                }
                vm.saveProgress(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Progress updates go into ViewModel StateFlow — PlayerScreen root NEVER recomposes every 500ms!
    LaunchedEffect(exoPlayer) {
        var tick = 0
        while (true) {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration.coerceAtLeast(0L)
            val buf = exoPlayer.bufferedPosition.coerceAtLeast(0L)
            vm.updateProgress(pos, dur, buf)
            val onlineSegs = vm.skipSegments.value
            val hasOnlineIntro = onlineSegs.any { it.type == SkipSegmentType.INTRO }
            val isTvWithoutOnlineIntro =
                vm.session.value?.mediaType == "tv" && vm.skipLookupCompleted.value && !hasOnlineIntro
            var seg = onlineSegs.firstOrNull {
                (it.type == SkipSegmentType.INTRO || it.type == SkipSegmentType.RECAP) &&
                    it.isActiveAt(pos) &&
                    it.startMs !in currentDismissedSkips
            }
            if (seg == null && isTvWithoutOnlineIntro) {
                val fixedManual = vm.manualIntro.value?.toFixedSkipSegmentOrNull()
                if (fixedManual != null &&
                    fixedManual.isActiveAt(pos) &&
                    fixedManual.startMs !in currentDismissedSkips
                ) {
                    seg = fixedManual
                }
            }
            if (activeSkipSegment != seg) activeSkipSegment = seg

            val curSession = vm.session.value ?: initialSession
            val curNextEp = vm.nextEpisodeTarget(curSession)
            val outroStartMs = vm.currentOutroStartMs()
            val nextEpVisible = curNextEp != null &&
                !currentDismissedNextEp &&
                vm.fallbackStatus.value == null &&
                vm.terminalError.value == null && (
                if (outroStartMs != null && outroStartMs > 60_000L) {
                    pos >= outroStartMs
                } else {
                    dur > 60_000L && (dur - pos) in 1..45_000L
                }
            )
            if (activeNextEpisodePrompt != nextEpVisible) activeNextEpisodePrompt = nextEpVisible

            val nowMs = android.os.SystemClock.uptimeMillis()
            if (vm.skipLookupCompleted.value && hasOnlineIntro) {
                introTracker.markPromptConsumed()
            }
            val curPrompt = pendingIntroPrompt
            if (curPrompt != null && (!isTvWithoutOnlineIntro || vm.manualIntro.value != null || nowMs - curPrompt.createdAtMs > 11_000L)) {
                pendingIntroPrompt = null
            }
            val canLearn = isTvWithoutOnlineIntro && vm.manualIntro.value == null && pendingIntroPrompt == null
            if (canLearn) {
                introTracker.pollCandidate(nowMs, isPlaying = exoPlayer.isPlaying && !osdVisible, eligible = true)?.let {
                    Log.i("VibesPlayer", "Manual intro candidate: dur=${it.durationMs}ms start=${it.startMs}ms")
                    pendingIntroPrompt = it
                }
            }
            if (exoPlayer.playbackState == Player.STATE_READY &&
                exoPlayer.isPlaying &&
                vm.terminalError.value == null &&
                vm.fallbackStatus.value == null
            ) {
                readyPlayingTicks++
                if (readyPlayingTicks >= 5) {
                    vm.markPlaybackConfirmed()
                }
            } else {
                readyPlayingTicks = 0
            }
            tick++
            if (tick % 10 == 0 && dur > 0L) {
                vm.saveProgress(pos, dur)
            }
            delay(500)
        }
    }

    // Auto-hide OSD after 5s when playing & no drawer open
    LaunchedEffect(osdVisible, osdTick, isPlaying, drawer) {
        if (osdVisible && isPlaying && drawer == PlayerDrawer.NONE) {
            delay(5000)
            osdVisible = false
        }
    }

    LaunchedEffect(seekIndicator) {
        if (seekIndicator != null) {
            delay(850)
            seekIndicator = null
        }
    }

    fun showOsd(target: OsdFocusTarget = OsdFocusTarget.SEEK_BAR) {
        osdFocusTarget = target
        osdVisible = true
        osdTick++
    }

    fun hideOsd() {
        osdVisible = false
    }

    fun seekBy(deltaMs: Long, showBadge: Boolean = true) {
        val beforePos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val dur = exoPlayer.duration.coerceAtLeast(0L)
        val target = if (dur > 0L) {
            (beforePos + deltaMs).coerceIn(0L, dur)
        } else {
            (beforePos + deltaMs).coerceAtLeast(0L)
        }
        val canTrackManualIntro = vm.session.value?.mediaType == "tv" &&
            vm.manualIntro.value == null &&
            (!vm.skipLookupCompleted.value || vm.skipSegments.value.none { it.type == SkipSegmentType.INTRO })
        if (canTrackManualIntro) {
            introTracker.onUserSeek(beforePos, target, android.os.SystemClock.uptimeMillis())
        }
        exoPlayer.seekTo(target)
        vm.updateProgress(target, dur, exoPlayer.bufferedPosition.coerceAtLeast(0L))
        if (showBadge) {
            seekIndicator = if (deltaMs < 0) "−${(-deltaMs) / 1000} с" else "+${deltaMs / 1000} с"
        }
        showOsd()
    }

    fun confirmManualIntroPrompt(cand: ManualIntroCandidate) {
        vm.saveManualIntro(cand.durationMs, cand.startMs)
        Log.i("VibesPlayer", "Manual intro saved: dur=${cand.durationMs}ms start=${cand.startMs}ms")
        pendingIntroPrompt = null
        seekIndicator = "Заставка сохранена (${FormatUtils.formatDurationMs(cand.durationMs)})"
    }

    fun skipByManualIntro(durationMs: Long) {
        val dur = exoPlayer.duration.coerceAtLeast(0L)
        val target = if (dur > 0L) {
            (exoPlayer.currentPosition + durationMs).coerceIn(0L, dur)
        } else {
            (exoPlayer.currentPosition + durationMs).coerceAtLeast(0L)
        }
        exoPlayer.seekTo(target)
        vm.updateProgress(target, dur, exoPlayer.bufferedPosition.coerceAtLeast(0L))
        hideOsd()
        seekIndicator = "Заставка пропущена"
    }

    fun skipCurrentSegment(seg: SkipSegment) {
        val dur = exoPlayer.duration.coerceAtLeast(0L)
        val target = if (dur > 0L) seg.endMs.coerceAtMost(dur) else seg.endMs
        exoPlayer.seekTo(target)
        vm.updateProgress(target, dur, exoPlayer.bufferedPosition.coerceAtLeast(0L))
        dismissedSkipStarts = dismissedSkipStarts + seg.startMs
        activeSkipSegment = null
        seekIndicator = if (seg.type == SkipSegmentType.RECAP) "Повтор пропущен" else "Заставка пропущена"
    }

    fun handleBack() {
        when {
            drawer != PlayerDrawer.NONE -> {
                val returnTarget = when (drawer) {
                    PlayerDrawer.AUDIO -> OsdFocusTarget.AUDIO
                    PlayerDrawer.SUBTITLES -> OsdFocusTarget.SUBTITLES
                    PlayerDrawer.EPISODES -> OsdFocusTarget.EPISODES
                    PlayerDrawer.NONE -> OsdFocusTarget.SEEK_BAR
                }
                drawer = PlayerDrawer.NONE
                showOsd(returnTarget)
            }
            osdVisible -> {
                hideOsd()
            }
            activeSkipSegment != null -> {
                val seg = activeSkipSegment
                if (seg != null) dismissedSkipStarts = dismissedSkipStarts + seg.startMs
                activeSkipSegment = null
            }
            pendingIntroPrompt != null -> {
                pendingIntroPrompt = null
            }
            activeNextEpisodePrompt -> {
                dismissedNextEpisode = true
                activeNextEpisodePrompt = false
            }
            else -> {
                vm.saveProgress(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
                vm.releaseTorrent()
                onExit()
            }
        }
    }

    // Back button works consistently in every drawer & player state
    BackHandler(enabled = true) { handleBack() }

    val nextEp = remember(activeSession) { vm.nextEpisodeTarget(activeSession) }
    val prevEp = remember(activeSession) { vm.prevEpisode(activeSession) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(playerRootFocus)
            .onPreviewKeyEvent { event ->
                // Intercept Back and Escape before Compose TV focus system can consume Back as Exit
                if (event.key == Key.Back || event.key == Key.Escape) {
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                        handleBack()
                    }
                    return@onPreviewKeyEvent true
                }
                // Consume matching KeyUp after OK toggled play/pause while OSD was hidden
                if (event.type == KeyEventType.KeyUp) {
                    if (consumeNextCenterUp && (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)) {
                        consumeNextCenterUp = false
                        return@onPreviewKeyEvent true
                    }
                    if (event.key == Key.MediaPlayPause || event.key == Key.MediaPlay || event.key == Key.MediaPause || event.key == Key.Spacebar) {
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent false
                }
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false

                if (drawer != PlayerDrawer.NONE) return@onPreviewKeyEvent false

                when {
                    event.key == Key.MediaPlayPause || event.key == Key.Spacebar -> {
                        if (event.nativeKeyEvent.repeatCount == 0) {
                            exoPlayer.playWhenReady = !exoPlayer.playWhenReady
                            showOsd()
                        }
                        true
                    }
                    event.key == Key.MediaPlay -> {
                        if (event.nativeKeyEvent.repeatCount == 0) {
                            exoPlayer.playWhenReady = true
                            showOsd()
                        }
                        true
                    }
                    event.key == Key.MediaPause -> {
                        if (event.nativeKeyEvent.repeatCount == 0) {
                            exoPlayer.playWhenReady = false
                            showOsd()
                        }
                        true
                    }
                    !osdVisible -> {
                        when (event.key) {
                            // Up or Down opens OSD focused on Seek Bar
                            Key.DirectionDown, Key.DirectionUp -> {
                                showOsd()
                                true
                            }
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                if (event.nativeKeyEvent.repeatCount == 0) {
                                    consumeNextCenterUp = true
                                    val seg = activeSkipSegment
                                    val prompt = pendingIntroPrompt
                                    when {
                                        seg != null -> skipCurrentSegment(seg)
                                        prompt != null -> confirmManualIntroPrompt(prompt)
                                        activeNextEpisodePrompt && nextEp != null -> switchToNextEpisodeNow(nextEp)
                                        else -> {
                                            exoPlayer.playWhenReady = !exoPlayer.playWhenReady
                                            showOsd()
                                        }
                                    }
                                }
                                true
                            }
                            Key.DirectionLeft, Key.MediaRewind -> {
                                seekBy(-10_000L)
                                true
                            }
                            Key.DirectionRight, Key.MediaFastForward -> {
                                seekBy(10_000L)
                                true
                            }
                            else -> false
                        }
                    }
                    else -> {
                        if (event.key == Key.DirectionUp || event.key == Key.DirectionDown ||
                            event.key == Key.DirectionLeft || event.key == Key.DirectionRight ||
                            event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                        ) {
                            osdTick++
                        }
                        false
                    }
                }
            }
            .focusable()
            .pointerInput(Unit) {
                detectTapGestures {
                    if (drawer != PlayerDrawer.NONE) {
                        val returnTarget = when (drawer) {
                            PlayerDrawer.AUDIO -> OsdFocusTarget.AUDIO
                            PlayerDrawer.SUBTITLES -> OsdFocusTarget.SUBTITLES
                            PlayerDrawer.EPISODES -> OsdFocusTarget.EPISODES
                            PlayerDrawer.NONE -> OsdFocusTarget.SEEK_BAR
                        }
                        drawer = PlayerDrawer.NONE
                        showOsd(returnTarget)
                    } else if (osdVisible) {
                        hideOsd()
                    } else {
                        showOsd()
                    }
                }
            }
    ) {
        // Video surface (never steals focus from Compose)
        val subtitleFraction = settings.subtitleSize.fraction
        val subtitleColor = settings.subtitleColor
        val captionStyle = remember(subtitleColor) {
            CaptionStyleCompat(
                Color(subtitleColor.argb).toArgb(),
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
                CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                android.graphics.Color.BLACK,
                Typeface.DEFAULT_BOLD
            )
        }
        val appliedSubtitleState = remember {
            object {
                var fraction: Float = -1f
                var color: SubtitleColor? = null
            }
        }
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    this.keepScreenOn = keepScreenOn
                    isFocusable = false
                    isFocusableInTouchMode = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { pv ->
                if (pv.keepScreenOn != keepScreenOn) {
                    pv.keepScreenOn = keepScreenOn
                }
                if (appliedSubtitleState.fraction != subtitleFraction ||
                    appliedSubtitleState.color != subtitleColor
                ) {
                    pv.subtitleView?.apply {
                        setApplyEmbeddedStyles(false)
                        setApplyEmbeddedFontSizes(false)
                        setFractionalTextSize(subtitleFraction)
                        setStyle(captionStyle)
                    }
                    appliedSubtitleState.fraction = subtitleFraction
                    appliedSubtitleState.color = subtitleColor
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Buffering spinner with isolated live torrent stats collection
        if (isBuffering && terminalError == null && fallbackStatus == null) {
            BufferingBadgeOverlay(
                statsFlow = vm.stats,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // Auto-fallback overlay while switching to next candidate after startup error
        if (fallbackStatus != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(VibesColors.PlayerOverlayScrim),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(horizontal = 48.dp)
                ) {
                    CircularProgressIndicator(
                        color = VibesColors.TextPrimary,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = fallbackStatus.orEmpty(),
                        color = VibesColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Error overlay
        if (terminalError != null) {
            LaunchedEffect(terminalError) {
                runCatching { errorPrimaryBtnFocus.requestFocus() }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(VibesColors.PlayerOverlayScrim),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(horizontal = 48.dp)
                ) {
                    Text(
                        text = terminalError.orEmpty(),
                        color = VibesColors.Danger,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        GlassActionButton(
                            text = "Повторить",
                            primary = true,
                            modifier = Modifier.focusRequester(errorPrimaryBtnFocus),
                            onClick = {
                                vm.retryCurrentSession(exoPlayer.currentPosition.coerceAtLeast(0L))
                            }
                        )
                        if (onOpenPicker != null) {
                            GlassActionButton(
                                text = "Выбрать источник",
                                primary = false,
                                onClick = {
                                    val (pickerSeason, pickerEpisode) = vm.errorPickerTarget()
                                    vm.releaseTorrent()
                                    onOpenPicker(pickerSeason, pickerEpisode)
                                }
                            )
                        }
                        GlassActionButton(
                            text = "Выход",
                            primary = false,
                            onClick = {
                                vm.releaseTorrent()
                                onExit()
                            }
                        )
                    }
                }
            }
        }

        // Brief auto-dismissing notice when switched to a similar release
        AnimatedVisibility(
            visible = fallbackNotice != null && terminalError == null && fallbackStatus == null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(260)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 28.dp)
        ) {
            Box(
                modifier = Modifier
                    .background(VibesColors.GlassPillDark, RoundedCornerShape(50))
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = fallbackNotice.orEmpty(),
                    color = VibesColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Brief seek indicator pill
        AnimatedVisibility(
            visible = seekIndicator != null,
            enter = fadeIn(tween(100)),
            exit = fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Box(
                modifier = Modifier
                    .background(VibesColors.GlassPillDark, RoundedCornerShape(50))
                    .padding(horizontal = 22.dp, vertical = 9.dp)
            ) {
                Text(
                    text = seekIndicator.orEmpty(),
                    color = VibesColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.opticalButtonText()
                )
            }
        }

        // Floating Skip Intro / Recap pill
        val visibleSkip = activeSkipSegment
        AnimatedVisibility(
            visible = visibleSkip != null && drawer == PlayerDrawer.NONE,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 48.dp, bottom = if (osdVisible) 136.dp else 44.dp)
        ) {
            if (visibleSkip != null) {
                PlayerCornerPill(
                    text = visibleSkip.label,
                    showOkBadge = !osdVisible,
                    onClick = { skipCurrentSegment(visibleSkip) }
                )
            }
        }

        // Subtle learning prompt for TV series WITHOUT online intro data
        val visiblePrompt = pendingIntroPrompt
        AnimatedVisibility(
            visible = visiblePrompt != null && visibleSkip == null && isManualIntroEligible && manualIntro == null && drawer == PlayerDrawer.NONE,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 48.dp, bottom = if (osdVisible) 136.dp else 44.dp)
        ) {
            if (visiblePrompt != null) {
                PlayerCornerPill(
                    text = "Запомнить заставку (${FormatUtils.formatDurationMs(visiblePrompt.durationMs)})?",
                    showOkBadge = !osdVisible,
                    onClick = { confirmManualIntroPrompt(visiblePrompt) }
                )
            }
        }

        // Floating Next Episode pill (matches Skip Intro translucent style with OK badge)
        AnimatedVisibility(
            visible = activeNextEpisodePrompt && nextEp != null && visibleSkip == null && visiblePrompt == null && drawer == PlayerDrawer.NONE,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 48.dp, bottom = if (osdVisible) 136.dp else 44.dp)
        ) {
            if (nextEp != null) {
                PlayerCornerPill(
                    text = "Следующая: ${FormatUtils.episodeCode(nextEp.season, nextEp.episode)}",
                    showOkBadge = !osdVisible,
                    onClick = { switchToNextEpisodeNow(nextEp) }
                )
            }
        }

        // Airy Apple TV+ translucent OSD (no "Раздача" button, Up from SeekBar hides OSD)
        AnimatedVisibility(
            visible = osdVisible && drawer == PlayerDrawer.NONE,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(150))
        ) {
            PlayerOsdLayer(
                activeSession = activeSession,
                isPlaying = isPlaying,
                prevEp = prevEp,
                nextEp = nextEp,
                progressFlow = vm.progress,
                statsFlow = vm.stats,
                seekBarFocus = seekBarFocus,
                playPauseFocus = playPauseFocus,
                audioBtnFocus = audioBtnFocus,
                subsBtnFocus = subsBtnFocus,
                episodesBtnFocus = episodesBtnFocus,
                onScrub = { deltaMs -> seekBy(deltaMs, showBadge = false) },
                onHideOsd = { hideOsd() },
                onBumpOsd = { osdTick++ },
                onTogglePlay = {
                    exoPlayer.playWhenReady = !exoPlayer.playWhenReady
                    showOsd()
                },
                onOpenAudio = { drawer = PlayerDrawer.AUDIO },
                onOpenSubs = { drawer = PlayerDrawer.SUBTITLES },
                onOpenEpisodes = { drawer = PlayerDrawer.EPISODES },
                onPrevEpisode = {
                    prevEp?.let {
                        vm.switchToEpisode(it, exoPlayer.currentPosition.coerceAtLeast(0L), exoPlayer.duration.coerceAtLeast(0L))
                        hideOsd()
                    }
                },
                onNextEpisode = {
                    nextEp?.let {
                        switchToNextEpisodeNow(it, markCurrentWatched = false)
                        hideOsd()
                    }
                },
                manualIntroDurationMs = if (isManualIntroEligible) manualIntro?.durationMs else null,
                onSkipManualIntro = {
                    manualIntro?.durationMs?.let { skipByManualIntro(it) }
                },
                onClearManualIntro = {
                    vm.clearManualIntro()
                    introTracker.resetForEpisode()
                    seekIndicator = "Заставка сброшена"
                }
            )
        }

        // Borderless frosted side glass drawer for Audio / Subtitles / Episodes
        AnimatedVisibility(
            visible = drawer != PlayerDrawer.NONE,
            enter = slideInHorizontally(tween(160)) { it } + fadeIn(tween(120)),
            exit = slideOutHorizontally(tween(140)) { it } + fadeOut(tween(100)),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            PlayerSideDrawer(
                drawer = drawer,
                audioTracks = audioTracks,
                subtitleTracks = subtitleTracks,
                activeSession = activeSession,
                settings = settings,
                drawerFirstFocus = drawerFirstFocus,
                onDismiss = { handleBack() },
                onSelectAudio = { entry ->
                    ExoTrackMapper.selectAudioTrack(exoPlayer, entry)
                    vm.rememberAudioChoice(entry.candidate)
                    drawer = PlayerDrawer.NONE
                    hideOsd()
                },
                onSelectSubtitle = { entry ->
                    ExoTrackMapper.selectSubtitleTrack(exoPlayer, entry)
                    vm.rememberSubtitleChoice(entry?.candidate)
                    drawer = PlayerDrawer.NONE
                    hideOsd()
                },
                onSubtitleSizeChange = { vm.setSubtitleSize(it) },
                onSubtitleColorChange = { vm.setSubtitleColor(it) },
                onSelectEpisode = { ep ->
                    vm.switchToEpisode(ep, exoPlayer.currentPosition.coerceAtLeast(0L), exoPlayer.duration.coerceAtLeast(0L))
                    drawer = PlayerDrawer.NONE
                    hideOsd()
                }
            )
        }
    }
}
