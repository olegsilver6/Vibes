package com.vibex.vibes.ui.player

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.vibex.vibes.domain.autoplay.PlaybackSession
import okhttp3.OkHttpClient

@OptIn(UnstableApi::class)
internal fun createVibesExoPlayer(
    context: Context,
    streamHttpClient: OkHttpClient
): ExoPlayer {
    val dsFactory = OkHttpDataSource.Factory(streamHttpClient)
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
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

    return ExoPlayer.Builder(context, renderersFactory)
        .setMediaSourceFactory(DefaultMediaSourceFactory(dsFactory, VibesExtractorsFactory()))
        .setLoadControl(loadControl)
        .setAudioAttributes(audioAttributes, true)
        .build()
        .apply {
            volume = 1f
            playWhenReady = true
        }
}

internal fun buildPlaybackMediaItem(session: PlaybackSession): MediaItem {
    val subs = session.externalSubtitles.map { ext ->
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
        .setUri(session.streamUrl)
        .setSubtitleConfigurations(subs)
        .build()
}
