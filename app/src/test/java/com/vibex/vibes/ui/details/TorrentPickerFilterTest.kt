package com.vibex.vibes.ui.details

import com.vibex.vibes.data.jacred.FfStream
import com.vibex.vibes.data.jacred.FfTags
import com.vibex.vibes.data.jacred.JacRedResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TorrentPickerFilterTest {

    private val gb = 1024.0 * 1024.0 * 1024.0

    private fun sampleEntries(): List<TorrentPickerEntry> {
        val r4kDvDub = JacRedResult(
            title = "Dune 2024 2160p Dolby Vision WEB-DL HEVC | Dub, Eng",
            magnetUri = "magnet:?xt=urn:btih:4k",
            seeders = 40,
            sizeRaw = 30.0 * gb,
            ffprobe = listOf(
                FfStream(codecType = "video", codecName = "hevc", width = 3840),
                FfStream(codecType = "audio", codecName = "eac3", tags = FfTags("rus", "Дубляж")),
                FfStream(codecType = "audio", codecName = "eac3", tags = FfTags("eng", "Original"))
            )
        )
        val r1080SdrRus = JacRedResult(
            title = "Dune 2024 1080p WEB-DL | MVO",
            magnetUri = "magnet:?xt=urn:btih:1080",
            seeders = 120,
            sizeRaw = 8.0 * gb,
            ffprobe = listOf(
                FfStream(codecType = "video", codecName = "h264", width = 1920),
                FfStream(codecType = "audio", codecName = "ac3", tags = FfTags("rus", "MVO"))
            )
        )
        val r720OrigZeroSize = JacRedResult(
            title = "Dune 2024 720p WEB-DL | Eng",
            magnetUri = "magnet:?xt=urn:btih:720",
            seeders = 15,
            sizeRaw = 0.0,
            ffprobe = listOf(
                FfStream(codecType = "video", codecName = "h264", width = 1280),
                FfStream(codecType = "audio", codecName = "aac", tags = FfTags("eng", "Original"))
            )
        )
        return TorrentPickerFilter.prepare(listOf(r720OrigZeroSize, r1080SdrRus, r4kDvDub))
    }

    @Test
    fun sortModes_orderEntriesCorrectlyIncludingZeroSizeLast() {
        val entries = sampleEntries()

        assertEquals(
            listOf("magnet:?xt=urn:btih:4k", "magnet:?xt=urn:btih:1080", "magnet:?xt=urn:btih:720"),
            TorrentPickerFilter.apply(entries, sortMode = TorrentSortMode.BEST).map { it.item.magnetUri }
        )
        assertEquals(
            listOf("magnet:?xt=urn:btih:1080", "magnet:?xt=urn:btih:4k", "magnet:?xt=urn:btih:720"),
            TorrentPickerFilter.apply(entries, sortMode = TorrentSortMode.SEEDS_DESC).map { it.item.magnetUri }
        )
        assertEquals(
            listOf("magnet:?xt=urn:btih:4k", "magnet:?xt=urn:btih:1080", "magnet:?xt=urn:btih:720"),
            TorrentPickerFilter.apply(entries, sortMode = TorrentSortMode.SIZE_DESC).map { it.item.magnetUri }
        )
        assertEquals(
            listOf("magnet:?xt=urn:btih:1080", "magnet:?xt=urn:btih:4k", "magnet:?xt=urn:btih:720"),
            TorrentPickerFilter.apply(entries, sortMode = TorrentSortMode.SIZE_ASC).map { it.item.magnetUri }
        )
    }

    @Test
    fun filters_qualityHdrAndAudioWorkAndExposeAvailableOptions() {
        val entries = sampleEntries()

        assertEquals(
            listOf(
                TorrentQualityFilter.ALL,
                TorrentQualityFilter.UHD_4K,
                TorrentQualityFilter.FHD_1080,
                TorrentQualityFilter.HD_720
            ),
            TorrentPickerFilter.availableQualities(entries)
        )
        assertTrue(TorrentPickerFilter.hasHdrMix(entries))
        assertEquals(
            listOf(
                TorrentAudioFilter.ALL,
                TorrentAudioFilter.DUB,
                TorrentAudioFilter.RUS,
                TorrentAudioFilter.ORIGINAL
            ),
            TorrentPickerFilter.availableAudioFilters(entries)
        )

        assertEquals(
            listOf("magnet:?xt=urn:btih:4k"),
            TorrentPickerFilter.apply(entries, qualityFilter = TorrentQualityFilter.UHD_4K).map { it.item.magnetUri }
        )
        assertEquals(
            listOf("magnet:?xt=urn:btih:4k"),
            TorrentPickerFilter.apply(entries, hdrOnly = true).map { it.item.magnetUri }
        )
        assertEquals(
            listOf("magnet:?xt=urn:btih:4k"),
            TorrentPickerFilter.apply(entries, audioFilter = TorrentAudioFilter.DUB).map { it.item.magnetUri }
        )
        assertEquals(
            listOf("magnet:?xt=urn:btih:4k", "magnet:?xt=urn:btih:1080"),
            TorrentPickerFilter.apply(entries, audioFilter = TorrentAudioFilter.RUS).map { it.item.magnetUri }
        )
        assertEquals(
            listOf("magnet:?xt=urn:btih:4k", "magnet:?xt=urn:btih:720"),
            TorrentPickerFilter.apply(entries, audioFilter = TorrentAudioFilter.ORIGINAL).map { it.item.magnetUri }
        )
    }

    @Test
    fun computeFacetsAndPrepareAnalyzed_matchLegacyHelpers() {
        val entries = sampleEntries()
        val facets = TorrentPickerFilter.computeFacets(entries)

        assertEquals(TorrentPickerFilter.availableQualities(entries), facets.qualities)
        assertEquals(TorrentPickerFilter.hasHdrMix(entries), facets.hasHdrMix)
        assertEquals(TorrentPickerFilter.availableAudioFilters(entries), facets.audioFilters)

        val viaAnalyzed = TorrentPickerFilter.prepareAnalyzed(entries.map { it.analyzed })
        assertEquals(entries, viaAnalyzed)
    }
}
