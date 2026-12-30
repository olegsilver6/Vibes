package com.vibex.vibes.domain.autoplay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackSelectorTest {

    private val audioTracks = listOf(
        MediaTrackCandidate(0, "eng", "English E-AC3 5.1", voice = "Original"),
        MediaTrackCandidate(1, "rus", "AC3 5.1 @ 640 kbps - MVO, LostFilm", voice = "MVO, LostFilm"),
        MediaTrackCandidate(2, "rus", "Дубляж Red Head Sound", voice = "Дубляж Red Head Sound")
    )

    private val subTracks = listOf(
        MediaTrackCandidate(0, "rus", "Русские Forced", subKind = "forced"),
        MediaTrackCandidate(1, "rus", "Русские Full", subKind = "full"),
        MediaTrackCandidate(2, "eng", "English SDH", subKind = "sdh")
    )

    @Test
    fun defaultPreference_picksRussianDubAndSubtitlesOff() {
        val pref = TrackPreference()
        assertEquals(2, TrackSelector.pickAudioIndex(audioTracks, pref))
        assertEquals(-1, TrackSelector.pickSubtitleIndex(subTracks, pref))
    }

    @Test
    fun savedVoice_matchesAcrossDifferentFormatting() {
        assertEquals("mvolostfilm", TrackSelector.normVoice("AC3 5.1 @ 640 kbps - MVO, LostFilm"))
        assertTrue(TrackSelector.sameVoice("mvolostfilm", "lostfilm"))

        val pref = TrackPreference(audioLang = "rus", audioVoice = "LostFilm")
        assertEquals(1, TrackSelector.pickAudioIndex(audioTracks, pref))
    }

    @Test
    fun savedSubtitlePreference_prefersRequestedKindThenFull() {
        val prefRusFull = TrackPreference(subtitlesEnabled = true, subLang = "rus", subKind = "full")
        assertEquals(1, TrackSelector.pickSubtitleIndex(subTracks, prefRusFull))

        val prefEngFull = TrackPreference(subtitlesEnabled = true, subLang = "eng", subKind = "full")
        assertEquals(2, TrackSelector.pickSubtitleIndex(subTracks, prefEngFull))
    }

    @Test
    fun forsedTypoAndForcedFlagAreClassifiedAsForced() {
        assertEquals("forced", TrackSelector.subKind("Forsed RUS"))
        assertEquals("forced", TrackSelector.subKind("RUS", isForcedFlag = true))
        assertEquals("full", TrackSelector.subKind("Full / 7kingdoms", isForcedFlag = true))
    }

    @Test
    fun savedSubtitleLabel_picksExactTrackOverForsedOrOtherFull() {
        val gotSubs = listOf(
            MediaTrackCandidate(0, "rus", "Forsed RUS", subKind = TrackSelector.subKind("Forsed RUS")),
            MediaTrackCandidate(1, "rus", "Full / Amedia", subKind = TrackSelector.subKind("Full / Amedia")),
            MediaTrackCandidate(2, "rus", "Full / 7kingdoms", subKind = TrackSelector.subKind("Full / 7kingdoms"))
        )
        val pref = TrackPreference(
            subtitlesEnabled = true,
            subLang = "rus",
            subKind = "full",
            subLabel = "Full / 7kingdoms"
        )
        assertEquals(2, TrackSelector.pickSubtitleIndex(gotSubs, pref))
    }

    @Test
    fun detectLang_recognizesLanguagesFromTagAndLabel() {
        assertEquals("rus", TrackSelector.detectLang("ru", "Track 1"))
        assertEquals("rus", TrackSelector.detectLang(null, "Дубляж Русский"))
        assertEquals("eng", TrackSelector.detectLang("und", "English SDH"))
        assertEquals("ukr", TrackSelector.detectLang(null, "Українська доріжка"))
        assertEquals("", TrackSelector.detectLang("und", "Track 99"))
    }
}
