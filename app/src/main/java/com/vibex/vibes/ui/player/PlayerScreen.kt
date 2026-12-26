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

private enum class PlayerDrawer { NONE, AUDIO, SUBTITLES, EPISODES }
private enum class OsdFocusTarget { SEEK_BAR, AUDIO, SUBTITLES, EPISODES }

private data class ExoTrackEntry(
    val group: Tracks.Group,
    val trackIndex: Int,
    val candidate: MediaTrackCandidate,
    val selected: Boolean,
    val supported: Boolean,
    val displayMeta: String
)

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
    val fallbackStatus by vm.fallbackStatus.collectAsState()
    val fallbackNotice by vm.fallbackNotice.collectAsState()
    val reconnectTrigger by vm.reconnectTrigger.collectAsState()
    val terminalError by vm.terminalError.collectAsState()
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
        val dsFactory = OkHttpDataSource.Factory(torrServerClient.streamHttpClient)
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        val memInfo = android.app.ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
        val targetBufferBytes = if (memInfo.totalMem in 1L..(2_600L * 1024L * 1024L)) {
            16 * 1024 * 1024
        } else {
            32 * 1024 * 1024
        }
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(10_000, 30_000, 2_500, 5_000)
            .setTargetBufferBytes(targetBufferBytes)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()

        // Force PCM decoding via bundled FFmpeg extension for reliable TV speaker audio
        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setAudioCapabilities(AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .build()
            }
        }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dsFactory, VibesExtractorsFactory()))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .build()
            .apply {
                volume = 1f
                playWhenReady = true
            }
    }

    fun buildMediaItem(s: PlaybackSession): MediaItem {
        val subs = s.externalSubtitles.map { ext ->
            val mime = when (ext.url.substringAfterLast('.', "").substringBefore('?').lowercase()) {
                "vtt" -> MimeTypes.TEXT_VTT
                "ass", "ssa" -> MimeTypes.TEXT_SSA
                else -> MimeTypes.APPLICATION_SUBRIP
            }
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(ext.url))
                .setMimeType(mime)
                .setLanguage(ext.lang.ifBlank { null })
                .setLabel(ext.label)
                .build()
        }
        return MediaItem.Builder()
            .setUri(s.streamUrl)
            .setSubtitleConfigurations(subs)
            .build()
    }

    fun applyAutoTracksIfReady(
        parsedAudio: List<ExoTrackEntry>,
        parsedSubs: List<ExoTrackEntry>,
        fileKey: String
    ) {
        if (!vm.prefLoaded.value || autoTracksAppliedForFile == fileKey) return
        if (parsedAudio.isEmpty() && parsedSubs.isEmpty()) return
        autoTracksAppliedForFile = fileKey
        val supportedAudio = parsedAudio.filter { it.supported }.ifEmpty { parsedAudio }
        val pref = vm.savedPref.value
        val pickedLocalIdx = TrackSelector.pickAudioIndex(
            candidates = supportedAudio.map { it.candidate },
            pref = pref,
            preferOriginalAudio = vm.settings.value.audioPreference == AudioPreference.ORIGINAL
        )
        val audioEntry = supportedAudio.getOrNull(pickedLocalIdx)
        val subIdx = TrackSelector.pickSubtitleIndex(parsedSubs.map { it.candidate }, pref)

        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        if (audioEntry != null) {
            Log.i("VibesPlayer", "Auto-selected audio: '${audioEntry.candidate.label}' (${audioEntry.displayMeta})")
            builder.setOverrideForType(TrackSelectionOverride(audioEntry.group.mediaTrackGroup, audioEntry.trackIndex))
        }
        if (subIdx in parsedSubs.indices) {
            val sub = parsedSubs[subIdx]
            Log.i("VibesPlayer", "Auto-selected subtitle: '${sub.candidate.label}' (${sub.displayMeta})")
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.setOverrideForType(TrackSelectionOverride(sub.group.mediaTrackGroup, sub.trackIndex))
        } else {
            Log.i("VibesPlayer", "Auto-selected subtitle: OFF (enabled=${pref.subtitlesEnabled}, lang=${pref.subLang}, kind=${pref.subKind}, label=${pref.subLabel})")
            builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        }
        exoPlayer.trackSelectionParameters = builder.build()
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
        exoPlayer.setMediaItem(buildMediaItem(activeSession))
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
                    val next = vm.nextEpisode()
                    if (next != null) {
                        vm.switchToEpisode(next, curPos, curDur, markCurrentWatched = true)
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
                val ffAudio = curSession.ffprobe?.filter { it.codecType == "audio" }.orEmpty()
                val ffSubs = curSession.ffprobe?.filter { it.codecType == "subtitle" }.orEmpty()

                val parsedAudio = mutableListOf<ExoTrackEntry>()
                val parsedSubs = mutableListOf<ExoTrackEntry>()

                for (group in tracks.groups) {
                    for (i in 0 until group.length) {
                        val format = group.getTrackFormat(i)
                        val isSel = group.isTrackSelected(i)
                        val isSup = group.isTrackSupported(i)
                        when (group.type) {
                            C.TRACK_TYPE_AUDIO -> {
                                val ff = ffAudio.getOrNull(parsedAudio.size)
                                val langTag = format.language ?: ff?.tags?.language
                                val rawLabel = format.label ?: ff?.tags?.title ?: "Дорожка ${parsedAudio.size + 1}"
                                val lang = TrackSelector.detectLang(langTag, rawLabel)
                                val codec = (format.sampleMimeType?.substringAfter('/') ?: ff?.codecName.orEmpty()).uppercase()
                                val ch = if (format.channelCount > 0) "${format.channelCount}.0" else ""
                                val meta = listOfNotNull(
                                    lang.uppercase().takeIf { it.isNotBlank() },
                                    codec.takeIf { it.isNotBlank() },
                                    ch.takeIf { it.isNotBlank() }
                                ).joinToString("  ·  ")
                                parsedAudio.add(
                                    ExoTrackEntry(
                                        group = group,
                                        trackIndex = i,
                                        candidate = MediaTrackCandidate(
                                            index = parsedAudio.size,
                                            lang = lang,
                                            label = rawLabel,
                                            voice = ff?.tags?.title ?: rawLabel
                                        ),
                                        selected = isSel,
                                        supported = isSup,
                                        displayMeta = meta
                                    )
                                )
                            }
                            C.TRACK_TYPE_TEXT -> {
                                val ff = ffSubs.getOrNull(parsedSubs.size)
                                val langTag = format.language ?: ff?.tags?.language
                                val rawLabel = format.label ?: ff?.tags?.title ?: "Субтитры ${parsedSubs.size + 1}"
                                val lang = TrackSelector.detectLang(langTag, rawLabel)
                                val isForcedFlag = (format.selectionFlags and C.SELECTION_FLAG_FORCED) != 0
                                val kind = TrackSelector.subKind(rawLabel, isForcedFlag)
                                val meta = listOfNotNull(
                                    lang.uppercase().takeIf { it.isNotBlank() },
                                    if (kind == "forced") "FORCED" else if (kind == "sdh") "SDH" else null
                                ).joinToString("  ·  ")
                                parsedSubs.add(
                                    ExoTrackEntry(
                                        group = group,
                                        trackIndex = i,
                                        candidate = MediaTrackCandidate(
                                            index = parsedSubs.size,
                                            lang = lang,
                                            label = rawLabel,
                                            subKind = kind
                                        ),
                                        selected = isSel,
                                        supported = isSup,
                                        displayMeta = meta
                                    )
                                )
                            }
                        }
                    }
                }

                audioTracks = parsedAudio
                subtitleTracks = parsedSubs

                val fileKey = "${curSession.torrentHash}:${curSession.fileId}"
                applyAutoTracksIfReady(parsedAudio, parsedSubs, fileKey)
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
            val curNextEp = vm.nextEpisode(curSession)
            val outroStartMs = vm.currentOutroStartMs()
            val nextEpVisible = curNextEp != null && !currentDismissedNextEp && (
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

    fun switchToNextEpisodeNow(ep: EpisodePlaylistItem) {
        activeNextEpisodePrompt = false
        vm.switchToEpisode(
            ep,
            exoPlayer.currentPosition.coerceAtLeast(0L),
            exoPlayer.duration.coerceAtLeast(0L),
            markCurrentWatched = true
        )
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

    val nextEp = remember(activeSession) { vm.nextEpisode(activeSession) }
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
                    keepScreenOn = true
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
                                text = "Выбрать раздачу",
                                primary = false,
                                onClick = {
                                    val cur = vm.session.value ?: activeSession
                                    vm.releaseTorrent()
                                    onOpenPicker(cur.season, cur.episode)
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
                    text = "Следующая: S${nextEp.season} E${nextEp.episode}",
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
                        vm.switchToEpisode(it, exoPlayer.currentPosition.coerceAtLeast(0L), exoPlayer.duration.coerceAtLeast(0L))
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
            Column(
                modifier = Modifier
                    .width(380.dp)
                    .fillMaxHeight()
                    .background(GlassDrawerTint)
                    .padding(horizontal = 26.dp, vertical = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                    Text(
                        text = when (drawer) {
                            PlayerDrawer.AUDIO -> "Аудиодорожки"
                            PlayerDrawer.SUBTITLES -> "Субтитры"
                            PlayerDrawer.EPISODES -> "Серии"
                            PlayerDrawer.NONE -> ""
                        },
                        color = VibesColors.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium
                    )

                    when (drawer) {
                        PlayerDrawer.AUDIO -> {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                itemsIndexed(audioTracks) { idx, entry ->
                                    DrawerRow(
                                        title = entry.candidate.label,
                                        subtitle = entry.displayMeta,
                                        selected = entry.selected,
                                        modifier = if (idx == 0) Modifier.focusRequester(drawerFirstFocus) else Modifier,
                                        onMoveLeft = { handleBack() },
                                        onClick = {
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .setOverrideForType(
                                                    TrackSelectionOverride(entry.group.mediaTrackGroup, entry.trackIndex)
                                                )
                                                .build()
                                            vm.rememberAudioChoice(entry.candidate)
                                            drawer = PlayerDrawer.NONE
                                            hideOsd()
                                        }
                                    )
                                }
                            }
                        }

                        PlayerDrawer.SUBTITLES -> {
                            val anySubSelected = subtitleTracks.any { it.selected }
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                item {
                                    DrawerRow(
                                        title = "Выключены",
                                        subtitle = "",
                                        selected = !anySubSelected,
                                        modifier = Modifier.focusRequester(drawerFirstFocus),
                                        onMoveLeft = { handleBack() },
                                        onClick = {
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                                .build()
                                            vm.rememberSubtitleChoice(null)
                                            drawer = PlayerDrawer.NONE
                                            hideOsd()
                                        }
                                    )
                                }
                                itemsIndexed(subtitleTracks) { _, entry ->
                                    DrawerRow(
                                        title = entry.candidate.label,
                                        subtitle = entry.displayMeta,
                                        selected = entry.selected,
                                        onMoveLeft = { handleBack() },
                                        onClick = {
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                                .setOverrideForType(
                                                    TrackSelectionOverride(entry.group.mediaTrackGroup, entry.trackIndex)
                                                )
                                                .build()
                                            vm.rememberSubtitleChoice(entry.candidate)
                                            drawer = PlayerDrawer.NONE
                                            hideOsd()
                                        }
                                    )
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Размер", color = VibesColors.TextCaption, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    SubtitleSize.entries.forEachIndexed { idx, sz ->
                                        val shortLabel = when (sz) {
                                            SubtitleSize.SMALL -> "S"
                                            SubtitleSize.NORMAL -> "M"
                                            SubtitleSize.LARGE -> "L"
                                            SubtitleSize.XLARGE -> "XL"
                                        }
                                        MiniChip(
                                            label = shortLabel,
                                            selected = settings.subtitleSize == sz,
                                            onMoveLeft = if (idx == 0) ({ handleBack() }) else null
                                        ) { vm.setSubtitleSize(sz) }
                                    }
                                }
                                Text("Цвет", color = VibesColors.TextCaption, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    SubtitleColor.entries.forEachIndexed { idx, c ->
                                        MiniChip(
                                            label = c.label,
                                            selected = settings.subtitleColor == c,
                                            onMoveLeft = if (idx == 0) ({ handleBack() }) else null
                                        ) { vm.setSubtitleColor(c) }
                                    }
                                }
                            }
                        }

                        PlayerDrawer.EPISODES -> {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                itemsIndexed(activeSession.playlist, key = { _, it -> "${it.season}_${it.episode}" }) { idx, ep ->
                                    val isCur = ep.season == activeSession.season && ep.episode == activeSession.episode
                                    DrawerRow(
                                        title = "S${ep.season} E${ep.episode}  ·  ${ep.title}",
                                        subtitle = if (isCur) "Сейчас играет" else "",
                                        selected = isCur,
                                        modifier = if (idx == 0) Modifier.focusRequester(drawerFirstFocus) else Modifier,
                                        onMoveLeft = { handleBack() },
                                        onClick = {
                                            vm.switchToEpisode(ep, exoPlayer.currentPosition.coerceAtLeast(0L), exoPlayer.duration.coerceAtLeast(0L))
                                            drawer = PlayerDrawer.NONE
                                            hideOsd()
                                        }
                                    )
                                }
                            }
                        }

                        PlayerDrawer.NONE -> Unit
                    }
            }
        }
    }
}

@Composable
private fun BufferingBadgeOverlay(
    statsFlow: StateFlow<TorrentLiveStats>,
    modifier: Modifier = Modifier
) {
    val stats by statsFlow.collectAsState()
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircularProgressIndicator(
            color = VibesColors.TextBody,
            strokeWidth = 2.dp,
            modifier = Modifier.size(36.dp)
        )
        Box(
            modifier = Modifier
                .background(VibesColors.GlassPillDark, RoundedCornerShape(50))
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            Text(
                text = "${FormatUtils.formatSpeedBytesPerSec(stats.downloadSpeedBytesPerSec)}  ·  ${stats.activePeers}/${stats.totalPeers} пиров",
                color = VibesColors.TextBody,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                softWrap = false,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PlayerCornerPill(
    text: String,
    showOkBadge: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .background(GlassSurfaceTint, RoundedCornerShape(50))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.SkipNext,
            contentDescription = null,
            tint = VibesColors.TextTertiary,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = text,
            color = VibesColors.TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.opticalButtonText()
        )
        if (showOkBadge) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(VibesColors.BadgeSurfaceSubtle)
                    .padding(horizontal = 5.dp, vertical = 1.5.dp)
            ) {
                Text(
                    text = "OK",
                    color = VibesColors.TextTertiary,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.opticalButtonText()
                )
            }
        }
    }
}

@Composable
private fun PlayerOsdLayer(
    activeSession: PlaybackSession,
    isPlaying: Boolean,
    prevEp: EpisodePlaylistItem?,
    nextEp: EpisodePlaylistItem?,
    progressFlow: StateFlow<PlaybackProgress>,
    statsFlow: StateFlow<TorrentLiveStats>,
    seekBarFocus: FocusRequester,
    playPauseFocus: FocusRequester,
    audioBtnFocus: FocusRequester,
    subsBtnFocus: FocusRequester,
    episodesBtnFocus: FocusRequester,
    onScrub: (Long) -> Unit,
    onHideOsd: () -> Unit,
    onBumpOsd: () -> Unit,
    onTogglePlay: () -> Unit,
    onOpenAudio: () -> Unit,
    onOpenSubs: () -> Unit,
    onOpenEpisodes: () -> Unit,
    onPrevEpisode: () -> Unit,
    onNextEpisode: () -> Unit,
    manualIntroDurationMs: Long? = null,
    onSkipManualIntro: () -> Unit = {},
    onClearManualIntro: () -> Unit = {}
) {
    val clockFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    var clockText by remember { mutableStateOf(clockFormatter.format(Date())) }
    val topGradient = remember {
        Brush.verticalGradient(listOf(VibesColors.PlayerOverlayScrim, Color.Transparent))
    }
    val bottomGradient = remember {
        Brush.verticalGradient(listOf(Color.Transparent, VibesColors.PlayerBottomGradMid, VibesColors.PlayerBottomGradEnd))
    }
    LaunchedEffect(Unit) {
        while (true) {
            clockText = clockFormatter.format(Date())
            delay(15_000)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Minimal top bar — NO bordered badges
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(topGradient)
                .padding(horizontal = 48.dp, vertical = 26.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = activeSession.title,
                    color = VibesColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val epCode = FormatUtils.episodeCode(activeSession.season, activeSession.episode)
                val sub = listOf(epCode, activeSession.episodeTitle).filter { it.isNotBlank() }.joinToString("  ·  ")
                if (sub.isNotBlank()) {
                    Text(text = sub, color = VibesColors.TextSecondary, fontSize = 12.sp)
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                OsdLiveStatsText(statsFlow = statsFlow)
                Text(
                    text = clockText,
                    color = VibesColors.TextBody,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Airy bottom bar with ultra-thin focusable timeline (NO "Раздача" button!)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(bottomGradient)
                .padding(horizontal = 48.dp, vertical = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OsdTimelineSection(
                progressFlow = progressFlow,
                seekBarFocus = seekBarFocus,
                playPauseFocus = playPauseFocus,
                onScrub = onScrub,
                onTogglePlay = onTogglePlay,
                onHideOsd = onHideOsd,
                onBumpOsd = onBumpOsd
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OsdIconCircle(
                        icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Пауза" else "Играть",
                        primary = true,
                        modifier = Modifier
                            .focusRequester(playPauseFocus)
                            .focusProperties { up = seekBarFocus },
                        onClick = onTogglePlay
                    )
                    OsdPill(
                        icon = Icons.Rounded.Audiotrack,
                        label = "Аудио",
                        modifier = Modifier
                            .focusRequester(audioBtnFocus)
                            .focusProperties { up = seekBarFocus },
                        onClick = onOpenAudio
                    )
                    OsdPill(
                        icon = Icons.Rounded.Subtitles,
                        label = "Субтитры",
                        modifier = Modifier
                            .focusRequester(subsBtnFocus)
                            .focusProperties { up = seekBarFocus },
                        onClick = onOpenSubs
                    )
                    if (manualIntroDurationMs != null && manualIntroDurationMs > 0L) {
                        OsdManualIntroPill(
                            progressFlow = progressFlow,
                            manualIntroDurationMs = manualIntroDurationMs,
                            seekBarFocus = seekBarFocus,
                            onSkipManualIntro = onSkipManualIntro,
                            onClearManualIntro = onClearManualIntro
                        )
                    }
                }

                if (activeSession.playlist.isNotEmpty() || prevEp != null || nextEp != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (prevEp != null) {
                            OsdIconCircle(
                                icon = Icons.Rounded.SkipPrevious,
                                contentDescription = "Предыдущая серия",
                                modifier = Modifier.focusProperties { up = seekBarFocus },
                                onClick = onPrevEpisode
                            )
                        }
                        if (activeSession.playlist.isNotEmpty()) {
                            OsdPill(
                                icon = Icons.AutoMirrored.Rounded.List,
                                label = "Серии",
                                modifier = Modifier
                                    .focusRequester(episodesBtnFocus)
                                    .focusProperties { up = seekBarFocus },
                                onClick = onOpenEpisodes
                            )
                        }
                        if (nextEp != null) {
                            OsdIconCircle(
                                icon = Icons.Rounded.SkipNext,
                                contentDescription = "Следующая серия",
                                modifier = Modifier.focusProperties { up = seekBarFocus },
                                onClick = onNextEpisode
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OsdLiveStatsText(statsFlow: StateFlow<TorrentLiveStats>) {
    val stats by statsFlow.collectAsState()
    Text(
        text = "${FormatUtils.formatSpeedBytesPerSec(stats.downloadSpeedBytesPerSec)}  ·  ${stats.activePeers}/${stats.totalPeers} пиров",
        color = VibesColors.TextCaption,
        fontSize = 11.sp,
        fontWeight = FontWeight.Normal,
        softWrap = false,
        maxLines = 1
    )
}

@Composable
private fun OsdTimelineSection(
    progressFlow: StateFlow<PlaybackProgress>,
    seekBarFocus: FocusRequester,
    playPauseFocus: FocusRequester,
    onScrub: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    onHideOsd: () -> Unit,
    onBumpOsd: () -> Unit
) {
    val prog by progressFlow.collectAsState()
    PlayerSeekBar(
        positionMs = prog.positionMs,
        durationMs = prog.durationMs,
        bufferedMs = prog.bufferedMs,
        focusRequester = seekBarFocus,
        downFocusRequester = playPauseFocus,
        onScrub = onScrub,
        onTogglePlay = onTogglePlay,
        onMoveUp = onHideOsd,
        onMoveDown = {
            onBumpOsd()
            runCatching { playPauseFocus.requestFocus() }
        }
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = FormatUtils.formatDurationMs(prog.positionMs),
            color = VibesColors.TextBody,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium
        )
        val remaining = (prog.durationMs - prog.positionMs).coerceAtLeast(0L)
        Text(
            text = "−${FormatUtils.formatDurationMs(remaining)}  /  ${FormatUtils.formatDurationMs(prog.durationMs)}",
            color = VibesColors.TextCaption,
            fontSize = 11.5.sp
        )
    }
}

@Composable
private fun OsdManualIntroPill(
    progressFlow: StateFlow<PlaybackProgress>,
    manualIntroDurationMs: Long,
    seekBarFocus: FocusRequester,
    onSkipManualIntro: () -> Unit,
    onClearManualIntro: () -> Unit
) {
    val prog by progressFlow.collectAsState()
    if (prog.positionMs < ManualIntroPref.OSD_BUTTON_WINDOW_MS) {
        OsdPill(
            icon = Icons.Rounded.SkipNext,
            label = "Пропустить +${FormatUtils.formatDurationMs(manualIntroDurationMs)}",
            modifier = Modifier.focusProperties { up = seekBarFocus },
            onClick = onSkipManualIntro,
            onLongClick = onClearManualIntro
        )
    }
}

@Composable
private fun PlayerSeekBar(
    positionMs: Long,
    durationMs: Long,
    bufferedMs: Long,
    focusRequester: FocusRequester,
    downFocusRequester: FocusRequester,
    onScrub: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var lastScrubTime by remember { mutableLongStateOf(0L) }
    var scrubStreak by remember { mutableIntStateOf(0) }

    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val buffered = if (durationMs > 0L) (bufferedMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val trackHeight by animateDpAsState(
        targetValue = if (focused) 5.dp else 3.dp,
        animationSpec = tween(durationMillis = 100, easing = FastOutSlowInEasing),
        label = "seekTrackHeight"
    )

    fun nextStepMs(): Long {
        val now = System.currentTimeMillis()
        scrubStreak = if (now - lastScrubTime < 380L) scrubStreak + 1 else 1
        lastScrubTime = now
        return when {
            scrubStreak >= 10 -> 60_000L
            scrubStreak >= 4 -> 30_000L
            else -> 10_000L
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (focused) 48.dp else 24.dp)
            .focusRequester(focusRequester)
            .focusProperties { down = downFocusRequester }
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter) {
                    if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) {
                        onTogglePlay()
                    }
                    return@onPreviewKeyEvent true
                }
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionLeft -> {
                        onScrub(-nextStepMs())
                        true
                    }
                    Key.DirectionRight -> {
                        onScrub(nextStepMs())
                        true
                    }
                    Key.DirectionUp -> {
                        onMoveUp()
                        true
                    }
                    Key.DirectionDown -> {
                        onMoveDown()
                        true
                    }
                    else -> false
                }
            }
            .focusable(),
        contentAlignment = Alignment.BottomStart
    ) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val thumbOffsetX = (progress * widthPx).roundToInt()

        if (focused) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset {
                        val bubbleHalfPx = 32.dp.roundToPx()
                        val clamped = (thumbOffsetX - bubbleHalfPx).coerceIn(
                            0,
                            (widthPx.toInt() - bubbleHalfPx * 2).coerceAtLeast(0)
                        )
                        IntOffset(clamped, 0)
                    }
                    .clip(RoundedCornerShape(6.dp))
                    .background(VibesColors.FocusBorder)
                    .padding(horizontal = 9.dp, vertical = 2.dp)
            ) {
                Text(
                    text = FormatUtils.formatDurationMs(positionMs),
                    color = VibesColors.Obsidian,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    softWrap = false,
                    maxLines = 1,
                    modifier = Modifier.opticalButtonText()
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(RoundedCornerShape(50))
                    .background(VibesColors.SeekTrackBackground)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(buffered)
                        .height(trackHeight)
                        .clip(RoundedCornerShape(50))
                        .background(VibesColors.TrackBuffer)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(trackHeight)
                        .clip(RoundedCornerShape(50))
                        .background(VibesColors.TextEmphasis)
                )
            }

            if (focused) {
                Box(
                    modifier = Modifier
                        .offset {
                            val r = 6.dp.roundToPx()
                            IntOffset((thumbOffsetX - r).coerceIn(0, (widthPx.toInt() - r * 2).coerceAtLeast(0)), 0)
                        }
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(VibesColors.FocusBorder)
                )
            }
        }
    }
}

@Composable
private fun OsdIconCircle(
    icon: ImageVector,
    contentDescription: String,
    primary: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scaleState = animateFloatAsState(
        targetValue = if (focused) 1.07f else 1f,
        animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
        label = "osdCircleScale"
    )
    val fg = when {
        focused -> VibesColors.Obsidian
        else -> VibesColors.TextEmphasis
    }
    val bg = when {
        focused -> VibesColors.FocusBorder
        primary -> VibesColors.ControlHighlight
        else -> VibesColors.ControlMedium
    }

    Box(
        modifier = modifier
            .size(38.dp)
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
            .background(bg, CircleShape)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyUp && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter)) {
                    onClick()
                    true
                } else false
            }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = fg,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun OsdPill(
    icon: ImageVector,
    label: String,
    primary: Boolean = false,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var focused by remember { mutableStateOf(false) }
    var centerDownReceived by remember { mutableStateOf(false) }
    var longPressJob by remember { mutableStateOf<Job?>(null) }
    var longPressTriggered by remember { mutableStateOf(false) }
    val scaleState = animateFloatAsState(
        targetValue = if (focused) 1.03f else 1f,
        animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
        label = "osdPillScale"
    )
    val fg = when {
        focused -> VibesColors.Obsidian
        else -> VibesColors.TextEmphasis
    }
    val pillShape = RoundedCornerShape(50)
    val bg = when {
        focused -> VibesColors.FocusBorder
        primary -> VibesColors.ControlHighlight
        else -> VibesColors.ControlMedium
    }

    Row(
        modifier = modifier
            .height(36.dp)
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
            .background(bg, pillShape)
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) {
                    centerDownReceived = false
                    longPressJob?.cancel()
                    longPressJob = null
                    longPressTriggered = false
                }
            }
            .onPreviewKeyEvent { e ->
                val isCenter = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (!isCenter) return@onPreviewKeyEvent false
                if (onLongClick != null) {
                    when (e.type) {
                        KeyEventType.KeyDown -> {
                            if (e.nativeKeyEvent.repeatCount == 0) {
                                longPressTriggered = false
                                longPressJob?.cancel()
                                longPressJob = scope.launch {
                                    delay(android.view.ViewConfiguration.getLongPressTimeout().toLong().coerceAtMost(420L))
                                    longPressTriggered = true
                                    onLongClick()
                                }
                            }
                            true
                        }
                        KeyEventType.KeyUp -> {
                            longPressJob?.cancel()
                            longPressJob = null
                            if (!longPressTriggered) onClick()
                            longPressTriggered = false
                            true
                        }
                        else -> false
                    }
                } else {
                    when (e.type) {
                        KeyEventType.KeyDown -> {
                            if (e.nativeKeyEvent.repeatCount == 0) centerDownReceived = true
                            true
                        }
                        KeyEventType.KeyUp -> {
                            val fire = centerDownReceived
                            centerDownReceived = false
                            if (fire) onClick()
                            true
                        }
                        else -> false
                    }
                }
            }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(15.dp))
        Text(
            text = label,
            color = fg,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            softWrap = false,
            maxLines = 1,
            modifier = Modifier.opticalButtonText()
        )
    }
}

@Composable
private fun DrawerRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onMoveLeft: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scaleState = animateFloatAsState(
        targetValue = if (focused) 1.015f else 1f,
        animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
        label = "drawerRowScale"
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
            .background(
                when {
                    focused -> VibesColors.FocusBorder
                    selected -> VibesColors.ControlSelected
                    else -> VibesColors.ControlRowDim
                },
                RoundedCornerShape(10.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (onMoveLeft != null && e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft && e.nativeKeyEvent.repeatCount == 0) {
                    onMoveLeft()
                    true
                } else if (e.type == KeyEventType.KeyUp && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter)) {
                    onClick()
                    true
                } else false
            }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = if (focused) VibesColors.Obsidian else VibesColors.TextPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = if (focused) VibesColors.TextOnFocusSecondary else VibesColors.TextMuted,
                    fontSize = 10.5.sp
                )
            }
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = if (focused) VibesColors.Obsidian else VibesColors.TextBody,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun MiniChip(
    label: String,
    selected: Boolean,
    onMoveLeft: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .background(
                when {
                    focused -> VibesColors.FocusBorder
                    selected -> VibesColors.ControlSelected
                    else -> VibesColors.InputSurface
                },
                RoundedCornerShape(50)
            )
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (onMoveLeft != null && e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft && e.nativeKeyEvent.repeatCount == 0) {
                    onMoveLeft()
                    true
                } else if (e.type == KeyEventType.KeyUp && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter)) {
                    onClick()
                    true
                } else false
            }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            color = when {
                focused -> VibesColors.Obsidian
                selected -> VibesColors.TextPrimary
                else -> VibesColors.TextSecondary
            },
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            softWrap = false,
            maxLines = 1,
            modifier = Modifier.opticalButtonText()
        )
    }
}
