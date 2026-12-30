package com.vibex.vibes.ui.player

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import com.vibex.vibes.data.jacred.FfStream
import com.vibex.vibes.domain.autoplay.MediaTrackCandidate
import com.vibex.vibes.domain.autoplay.TrackPreference
import com.vibex.vibes.domain.autoplay.TrackSelector

internal data class ExoTrackEntry(
    val group: Tracks.Group,
    val trackIndex: Int,
    val candidate: MediaTrackCandidate,
    val selected: Boolean,
    val supported: Boolean,
    val displayMeta: String
)

internal data class ParsedExoTracks(
    val audio: List<ExoTrackEntry>,
    val subtitles: List<ExoTrackEntry>
)

internal object ExoTrackMapper {
    private const val TAG = "VibesPlayer"

    fun parseTracks(tracks: Tracks, ffprobe: List<FfStream>?): ParsedExoTracks {
        val ffAudio = ffprobe?.filter { it.codecType == "audio" }.orEmpty()
        val ffSubs = ffprobe?.filter { it.codecType == "subtitle" }.orEmpty()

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

        return ParsedExoTracks(audio = parsedAudio, subtitles = parsedSubs)
    }

    fun applyAutoSelection(
        exoPlayer: ExoPlayer,
        parsedAudio: List<ExoTrackEntry>,
        parsedSubs: List<ExoTrackEntry>,
        pref: TrackPreference,
        preferOriginalAudio: Boolean
    ) {
        val supportedAudio = parsedAudio.filter { it.supported }.ifEmpty { parsedAudio }
        val pickedLocalIdx = TrackSelector.pickAudioIndex(
            candidates = supportedAudio.map { it.candidate },
            pref = pref,
            preferOriginalAudio = preferOriginalAudio
        )
        val audioEntry = supportedAudio.getOrNull(pickedLocalIdx)
        val subIdx = TrackSelector.pickSubtitleIndex(parsedSubs.map { it.candidate }, pref)

        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        if (audioEntry != null) {
            Log.i(TAG, "Auto-selected audio: '${audioEntry.candidate.label}' (${audioEntry.displayMeta})")
            builder.setOverrideForType(TrackSelectionOverride(audioEntry.group.mediaTrackGroup, audioEntry.trackIndex))
        }
        if (subIdx in parsedSubs.indices) {
            val sub = parsedSubs[subIdx]
            Log.i(TAG, "Auto-selected subtitle: '${sub.candidate.label}' (${sub.displayMeta})")
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.setOverrideForType(TrackSelectionOverride(sub.group.mediaTrackGroup, sub.trackIndex))
        } else {
            Log.i(TAG, "Auto-selected subtitle: OFF (enabled=${pref.subtitlesEnabled}, lang=${pref.subLang}, kind=${pref.subKind}, label=${pref.subLabel})")
            builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        }
        exoPlayer.trackSelectionParameters = builder.build()
    }

    fun selectAudioTrack(exoPlayer: ExoPlayer, entry: ExoTrackEntry) {
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setOverrideForType(TrackSelectionOverride(entry.group.mediaTrackGroup, entry.trackIndex))
            .build()
    }

    fun selectSubtitleTrack(exoPlayer: ExoPlayer, entry: ExoTrackEntry?) {
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        if (entry == null) {
            builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.setOverrideForType(TrackSelectionOverride(entry.group.mediaTrackGroup, entry.trackIndex))
        }
        exoPlayer.trackSelectionParameters = builder.build()
    }
}
