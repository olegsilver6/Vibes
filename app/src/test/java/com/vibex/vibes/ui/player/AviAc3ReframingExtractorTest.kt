package com.vibex.vibes.ui.player

import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableBitArray
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Ac3Util
import androidx.media3.extractor.TrackOutput
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.math.min

@androidx.annotation.OptIn(UnstableApi::class)
class AviAc3ReframingExtractorTest {

    private class EmittedSample(
        val timeUs: Long,
        val flags: Int,
        val data: ByteArray
    )

    private class RecordingTrackOutput : TrackOutput {
        val formats = mutableListOf<Format>()
        val samples = mutableListOf<EmittedSample>()
        private val pending = ByteArrayOutputStream()

        override fun format(format: Format) {
            formats.add(format)
        }

        override fun sampleData(
            input: DataReader,
            length: Int,
            allowEndOfInput: Boolean,
            sampleDataPart: Int
        ): Int {
            val tmp = ByteArray(length)
            val read = input.read(tmp, 0, length)
            if (read > 0) pending.write(tmp, 0, read)
            return read
        }

        override fun sampleData(
            data: ParsableByteArray,
            length: Int,
            sampleDataPart: Int
        ) {
            val tmp = ByteArray(length)
            data.readBytes(tmp, 0, length)
            pending.write(tmp)
        }

        override fun sampleMetadata(
            timeUs: Long,
            flags: Int,
            size: Int,
            offset: Int,
            cryptoData: TrackOutput.CryptoData?
        ) {
            val all = pending.toByteArray()
            pending.reset()
            samples.add(EmittedSample(timeUs, flags, all.copyOfRange(0, size)))
        }
    }

    private fun makeAc3Frame(seq: Int): ByteArray {
        val frame = ByteArray(1536)
        // Standard AC-3 48 kHz, 384 kbps (frmsizecod=28 -> 0x1C), 5.1 (acmod=7, lfeon=1)
        frame[0] = 0x0B
        frame[1] = 0x77
        frame[2] = 0x00
        frame[3] = 0x00
        frame[4] = 0x1C // fscod=0 (48kHz), frmsizecod=28 (384 kbps -> 1536 bytes)
        frame[5] = 0x40 // bsid=8 (standard AC-3), bsmod=0
        frame[6] = 0xE1.toByte() // acmod=7 (3/2) + lfeon=1
        frame[7] = seq.toByte()
        for (i in 8 until frame.size) {
            frame[i] = ((seq * 31 + i) and 0x7F).toByte()
        }
        // Sanity check frame parses cleanly with Media3 Ac3Util
        val info = Ac3Util.parseAc3SyncframeInfo(ParsableBitArray(frame))
        assertEquals(1536, info.frameSize)
        assertEquals(48000, info.sampleRate)
        assertEquals(1536, info.sampleCount)
        return frame
    }

    private fun feedChunked(output: Ac3AviTrackOutput, stream: ByteArray, chunkSizes: List<Int>) {
        var offset = 0
        var idx = 0
        while (offset < stream.size) {
            val sz = min(chunkSizes[idx % chunkSizes.size], stream.size - offset)
            val reader = object : DataReader {
                var pos = 0
                override fun read(buffer: ByteArray, destOffset: Int, length: Int): Int {
                    val toCopy = min(length, sz - pos)
                    if (toCopy <= 0) return -1
                    System.arraycopy(stream, offset + pos, buffer, destOffset, toCopy)
                    pos += toCopy
                    return toCopy
                }
            }
            var rem = sz
            while (rem > 0) {
                val n = output.sampleData(reader, rem, false, TrackOutput.SAMPLE_DATA_PART_MAIN)
                rem -= n
            }
            // Deliberately pass bogus 125us-incrementing timestamps like AviExtractor does
            output.sampleMetadata((idx + 1) * 125L, 1, sz, 0, null)
            offset += sz
            idx++
        }
    }

    @Test
    fun reframer_rebuildsMidFrameSlicedAc3ChunksWithExactPts() {
        val frames = (0 until 25).map(::makeAc3Frame)
        val combined = ByteArrayOutputStream().apply {
            frames.forEach { write(it) }
        }.toByteArray()

        val recorder = RecordingTrackOutput()
        val reframer = Ac3AviTrackOutput(recorder)
        reframer.format(
            Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_AC3)
                .setChannelCount(6)
                .setSampleRate(48000)
                .build()
        )

        // Exact chunk sizes observed in Harry.Potter.S01.E01.avi
        feedChunked(reframer, combined, listOf(24000, 2003, 2002, 2002, 2002))

        // All 25 complete frames must be emitted with exact 32 ms spacing
        assertEquals(25, recorder.samples.size)
        for (i in 0 until 25) {
            val s = recorder.samples[i]
            assertEquals("PTS mismatch at frame $i", i * 32_000L, s.timeUs)
            assertEquals(1536, s.data.size)
            assertArrayEquals("Content mismatch at frame $i", frames[i], s.data)
        }
    }

    @Test
    fun reframer_resyncsAfterSeekIgnoringFalseSyncword() {
        val frames = (0 until 6).map(::makeAc3Frame)
        val stream = ByteArrayOutputStream().apply {
            // Leading garbage containing a false 0x0B 0x77 syncword
            val garbage = ByteArray(100) { 0x55 }
            garbage[12] = 0x0B
            garbage[13] = 0x77
            garbage[16] = 0x1C
            garbage[17] = 0x40
            write(garbage)
            frames.forEach { write(it) }
        }.toByteArray()

        val recorder = RecordingTrackOutput()
        val reframer = Ac3AviTrackOutput(recorder)
        reframer.format(
            Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_AC3)
                .setChannelCount(6)
                .setSampleRate(48000)
                .build()
        )
        reframer.reset(anchorTimeUs = 60_000_000L)

        feedChunked(reframer, stream, listOf(500, 777, 2002))

        assertEquals(6, recorder.samples.size)
        for (i in 0 until 6) {
            val s = recorder.samples[i]
            assertEquals(60_000_000L + i * 32_000L, s.timeUs)
            assertArrayEquals(frames[i], s.data)
        }
    }

    @Test
    fun nonAc3Track_passesThroughUntouched() {
        val recorder = RecordingTrackOutput()
        val reframer = Ac3AviTrackOutput(recorder)
        reframer.format(
            Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_AAC)
                .setChannelCount(2)
                .setSampleRate(48000)
                .build()
        )
        val payload = byteArrayOf(1, 2, 3, 4, 5)
        reframer.sampleData(ParsableByteArray(payload), payload.size, TrackOutput.SAMPLE_DATA_PART_MAIN)
        reframer.sampleMetadata(123_456L, 1, payload.size, 0, null)

        assertEquals(1, recorder.samples.size)
        assertEquals(123_456L, recorder.samples[0].timeUs)
        assertArrayEquals(payload, recorder.samples[0].data)
    }
}
