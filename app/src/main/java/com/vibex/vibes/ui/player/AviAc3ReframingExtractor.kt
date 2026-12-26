package com.vibex.vibes.ui.player

import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableBitArray
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.extractor.Ac3Util
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SniffFailure
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.avi.AviExtractor
import androidx.media3.extractor.text.SubtitleParser
import java.io.EOFException
import kotlin.math.min

/**
 * ExtractorsFactory that wraps Media3's [AviExtractor] with [AviAc3ReframingExtractor]
 * to reframe mid-frame-sliced AC-3 / E-AC-3 chunks and recompute accurate PTS timestamps.
 * Other containers pass straight through with zero overhead.
 */
@OptIn(UnstableApi::class)
class VibesExtractorsFactory(
    private val delegate: DefaultExtractorsFactory = DefaultExtractorsFactory()
) : ExtractorsFactory {

    override fun setSubtitleParserFactory(subtitleParserFactory: SubtitleParser.Factory): ExtractorsFactory {
        delegate.setSubtitleParserFactory(subtitleParserFactory)
        return this
    }

    @Deprecated("Deprecated in Java")
    override fun experimentalSetTextTrackTranscodingEnabled(textTrackTranscodingEnabled: Boolean): ExtractorsFactory {
        @Suppress("DEPRECATION")
        delegate.experimentalSetTextTrackTranscodingEnabled(textTrackTranscodingEnabled)
        return this
    }

    override fun createExtractors(): Array<Extractor> =
        wrapAvi(delegate.createExtractors())

    override fun createExtractors(
        uri: Uri,
        responseHeaders: MutableMap<String, MutableList<String>>
    ): Array<Extractor> =
        wrapAvi(delegate.createExtractors(uri, responseHeaders))

    private fun wrapAvi(extractors: Array<Extractor>): Array<Extractor> {
        for (i in extractors.indices) {
            val e = extractors[i]
            if (e is AviExtractor) {
                extractors[i] = AviAc3ReframingExtractor(e)
            }
        }
        return extractors
    }
}

/**
 * Wraps [AviExtractor] and attaches [Ac3AviTrackOutput] to audio tracks.
 * The track output stays completely dormant (zero buffer allocation) unless the
 * track format is AC-3 / E-AC-3 / E-AC-3-JOC.
 */
@OptIn(UnstableApi::class)
internal class AviAc3ReframingExtractor(
    private val delegate: AviExtractor
) : Extractor {

    private var seekMap: SeekMap? = null
    private val audioTrackOutputs = mutableListOf<Ac3AviTrackOutput>()

    override fun sniff(input: ExtractorInput): Boolean = delegate.sniff(input)

    override fun getSniffFailureDetails(): MutableList<SniffFailure> = delegate.sniffFailureDetails

    override fun init(output: ExtractorOutput) {
        delegate.init(object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput {
                val real = output.track(id, type)
                if (type == C.TRACK_TYPE_AUDIO) {
                    val wrapped = Ac3AviTrackOutput(real)
                    audioTrackOutputs.add(wrapped)
                    return wrapped
                }
                return real
            }

            override fun endTracks() {
                output.endTracks()
            }

            override fun seekMap(seekMap: SeekMap) {
                this@AviAc3ReframingExtractor.seekMap = seekMap
                output.seekMap(seekMap)
            }
        })
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int =
        delegate.read(input, seekPosition)

    override fun seek(position: Long, timeUs: Long) {
        val anchorUs = if (position == 0L) {
            0L
        } else {
            val points = seekMap?.getSeekPoints(timeUs)
            when {
                points == null -> timeUs
                points.first.position == position -> points.first.timeUs
                points.second.position == position -> points.second.timeUs
                else -> timeUs
            }
        }
        delegate.seek(position, timeUs)
        for (i in audioTrackOutputs.indices) {
            audioTrackOutputs[i].reset(anchorUs)
        }
    }

    override fun release() {
        delegate.release()
    }

    override fun getUnderlyingImplementation(): Extractor = delegate
}

/**
 * Lazily-activated AC-3 / E-AC-3 syncframe reframer for AVI `01wb` chunks.
 *
 * Typical AVI muxers slice AC-3 streams at video-frame boundaries (e.g. ~2002 bytes)
 * and declare `dwSampleSize=1, dwScale=1, dwRate=48000`, which causes Media3's
 * [AviExtractor] to emit broken packets and microsecond-scale timestamps.
 *
 * This wrapper accumulates raw bytes into a compact reusable buffer (8 KB initial,
 * capped at 256 KB), finds real `0x0B 0x77` syncframes verified against the next frame
 * boundary, and emits complete frames with exact sample-counted PTS timestamps.
 */
@OptIn(UnstableApi::class)
internal class Ac3AviTrackOutput(
    private val delegate: TrackOutput
) : TrackOutput {

    private var active = false
    private var buffer: ByteArray? = null
    private var readPos = 0
    private var writePos = 0
    private var synced = false
    private var baseTimeUs = 0L
    private var emittedSamples = 0L
    private var currentFormat: Format? = null
    private var formatUpdatedFromStream = false

    private val scratchBitArray = ParsableBitArray()
    private val scratchByteArray = ParsableByteArray()

    override fun format(format: Format) {
        currentFormat = format
        val isAc3 = format.sampleMimeType in AC3_MIMES
        active = isAc3
        if (isAc3) {
            if (buffer == null) {
                buffer = ByteArray(INITIAL_BUFFER_BYTES)
            }
            runCatching {
                Log.i(
                    TAG,
                    "AVI AC-3 reframer enabled: mime=${format.sampleMimeType} ch=${format.channelCount} rate=${format.sampleRate}"
                )
            }
        }
        delegate.format(format)
    }

    fun reset(anchorTimeUs: Long) {
        readPos = 0
        writePos = 0
        synced = false
        baseTimeUs = anchorTimeUs.coerceAtLeast(0L)
        emittedSamples = 0L
    }

    override fun sampleData(
        input: DataReader,
        length: Int,
        allowEndOfInput: Boolean,
        sampleDataPart: Int
    ): Int {
        if (!active) {
            return delegate.sampleData(input, length, allowEndOfInput, sampleDataPart)
        }
        if (length <= 0) return 0
        val buf = ensureWritable(min(length, MAX_BUFFER_BYTES))
        val available = buf.size - writePos
        val toRead = min(length, available)
        val bytesRead = input.read(buf, writePos, toRead)
        if (bytesRead == C.RESULT_END_OF_INPUT) {
            if (allowEndOfInput) return C.RESULT_END_OF_INPUT
            throw EOFException()
        }
        writePos += bytesRead
        drainFrames()
        return bytesRead
    }

    override fun sampleData(
        data: ParsableByteArray,
        length: Int,
        sampleDataPart: Int
    ) {
        if (!active) {
            delegate.sampleData(data, length, sampleDataPart)
            return
        }
        var remaining = length
        while (remaining > 0) {
            val chunk = min(remaining, MAX_BUFFER_BYTES)
            val buf = ensureWritable(chunk)
            val toCopy = min(remaining, buf.size - writePos)
            data.readBytes(buf, writePos, toCopy)
            writePos += toCopy
            remaining -= toCopy
            drainFrames()
        }
    }

    override fun sampleMetadata(
        timeUs: Long,
        flags: Int,
        size: Int,
        offset: Int,
        cryptoData: TrackOutput.CryptoData?
    ) {
        if (!active) {
            delegate.sampleMetadata(timeUs, flags, size, offset, cryptoData)
        }
        // When active, AviExtractor's chunk timestamps and sizes are ignored because
        // drainFrames() emits complete AC-3 frames with exact sample-counted PTS.
    }

    private fun ensureWritable(needed: Int): ByteArray {
        var buf = buffer ?: ByteArray(INITIAL_BUFFER_BYTES).also { buffer = it }
        if (buf.size - writePos >= needed) return buf

        // First compact already-consumed prefix.
        compact(buf)
        if (buf.size - writePos >= needed) return buf

        // Grow on demand up to MAX_BUFFER_BYTES.
        val required = writePos + needed
        if (buf.size < MAX_BUFFER_BYTES) {
            val newSize = min(MAX_BUFFER_BYTES, maxOf(buf.size * 2, required))
            buf = buf.copyOf(newSize)
            buffer = buf
        }
        if (buf.size - writePos >= needed) return buf

        // Hard cap reached (e.g., corrupted stream with no valid syncwords): drop oldest bytes.
        val drop = (required - buf.size).coerceAtMost(writePos)
        if (drop > 0) {
            val keep = writePos - drop
            if (keep > 0) {
                System.arraycopy(buf, drop, buf, 0, keep)
            }
            readPos = 0
            writePos = keep
            synced = false
        }
        return buf
    }

    private fun compact(buf: ByteArray) {
        if (readPos == 0) return
        val remaining = writePos - readPos
        if (remaining > 0) {
            System.arraycopy(buf, readPos, buf, 0, remaining)
        }
        readPos = 0
        writePos = remaining
    }

    private fun drainFrames() {
        val buf = buffer ?: return
        while (writePos - readPos >= 2) {
            val syncOffset = findSyncword(buf, readPos, writePos)
            if (syncOffset < 0) {
                // Keep trailing 0x0B in case a syncword straddles chunk boundary.
                val keepLast = buf[writePos - 1] == SYNC_BYTE_0
                readPos = if (keepLast) writePos - 1 else writePos
                synced = false
                break
            }
            if (syncOffset > readPos) {
                readPos = syncOffset
                synced = false
            }
            val available = writePos - readPos
            if (available < MIN_HEADER_BYTES) break

            val info = try {
                scratchBitArray.reset(buf, writePos)
                scratchBitArray.setPosition(readPos * 8)
                Ac3Util.parseAc3SyncframeInfo(scratchBitArray)
            } catch (_: Throwable) {
                null
            }

            if (info == null ||
                info.frameSize !in MIN_FRAME_SIZE..MAX_FRAME_SIZE ||
                info.sampleRate <= 0 ||
                info.sampleCount <= 0
            ) {
                readPos += 2
                synced = false
                continue
            }

            if (!synced) {
                // Wait until we can confirm the next frame starts with 0x0B 0x77.
                if (available < info.frameSize + 2) break
                val nextPos = readPos + info.frameSize
                if (buf[nextPos] != SYNC_BYTE_0 || buf[nextPos + 1] != SYNC_BYTE_1) {
                    readPos += 2
                    continue
                }
                synced = true
            }

            if (available < info.frameSize) break

            maybeUpdateFormat(info)

            val ptsUs = baseTimeUs + Util.scaleLargeTimestamp(
                emittedSamples,
                C.MICROS_PER_SECOND,
                info.sampleRate.toLong()
            )
            scratchByteArray.reset(buf, readPos + info.frameSize)
            scratchByteArray.position = readPos
            delegate.sampleData(scratchByteArray, info.frameSize)
            delegate.sampleMetadata(ptsUs, C.BUFFER_FLAG_KEY_FRAME, info.frameSize, 0, null)

            emittedSamples += info.sampleCount
            readPos += info.frameSize
        }

        if (readPos == writePos) {
            readPos = 0
            writePos = 0
        } else if (readPos >= buf.size / 2 || buf.size - writePos < COMPACT_TAIL_THRESHOLD) {
            compact(buf)
        }
    }

    private fun maybeUpdateFormat(info: Ac3Util.SyncFrameInfo) {
        if (formatUpdatedFromStream) return
        val cur = currentFormat ?: return
        val mime = info.mimeType ?: cur.sampleMimeType
        val changed = mime != cur.sampleMimeType ||
            info.sampleRate != cur.sampleRate ||
            info.channelCount != cur.channelCount
        if (changed) {
            val updated = cur.buildUpon()
                .setSampleMimeType(mime)
                .setChannelCount(info.channelCount)
                .setSampleRate(info.sampleRate)
                .build()
            currentFormat = updated
            delegate.format(updated)
        }
        formatUpdatedFromStream = true
    }

    private fun findSyncword(buf: ByteArray, start: Int, end: Int): Int {
        var i = start
        val limit = end - 1
        while (i < limit) {
            if (buf[i] == SYNC_BYTE_0 && buf[i + 1] == SYNC_BYTE_1) {
                return i
            }
            i++
        }
        return -1
    }

    companion object {
        private const val TAG = "VibesPlayer"
        private const val SYNC_BYTE_0: Byte = 0x0B
        private const val SYNC_BYTE_1: Byte = 0x77
        private const val MIN_HEADER_BYTES = 16
        private const val MIN_FRAME_SIZE = 16
        private const val MAX_FRAME_SIZE = 8192
        private const val INITIAL_BUFFER_BYTES = 8 * 1024
        private const val MAX_BUFFER_BYTES = 256 * 1024
        private const val COMPACT_TAIL_THRESHOLD = 4 * 1024

        private val AC3_MIMES = setOf(
            MimeTypes.AUDIO_AC3,
            MimeTypes.AUDIO_E_AC3,
            MimeTypes.AUDIO_E_AC3_JOC
        )
    }
}
