package com.lbnstudio.app

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/**
 * MediaExtractor and MediaCodec use different flag namespaces. Convert explicitly
 * before passing samples to MediaMuxer; encrypted samples cannot be copied by this
 * clear-sample muxing path because their crypto metadata is not preserved here.
 */
internal object AudioSampleFlagMapper {
    fun toCodecBufferFlags(sampleFlags: Int): Int {
        require(sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED == 0) {
            "Encrypted audio samples cannot be copied by the clear-audio segmenter."
        }
        val supportedFlags = MediaExtractor.SAMPLE_FLAG_SYNC or MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME
        require(sampleFlags and supportedFlags.inv() == 0) {
            "Unsupported audio sample flags: $sampleFlags"
        }
        var codecFlags = 0
        if (sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
            codecFlags = codecFlags or MediaCodec.BUFFER_FLAG_KEY_FRAME
        }
        if (sampleFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME != 0) {
            codecFlags = codecFlags or MediaCodec.BUFFER_FLAG_PARTIAL_FRAME
        }
        return codecFlags
    }
}

/**
 * Copies encoded audio samples into a standalone M4A segment. Seeking is sample/
 * sync-boundary dependent; the selected start is therefore best-effort.
 */
object AudioSegmenter {
    fun extract(inputPath: String, outputPath: String, startMs: Long, endMs: Long) {
        require(startMs >= 0L && endMs > startMs) { "Invalid audio segment range." }
        require(File(inputPath).isFile) { "Source audio is missing." }
        val target = File(outputPath)
        target.parentFile?.mkdirs()
        target.delete()
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(inputPath)
            var audioTrack = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(i)
                if ((candidate.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                    audioTrack = i
                    audioFormat = candidate
                    break
                }
            }
            require(audioTrack >= 0 && audioFormat != null) { "No audio track found in source." }
            extractor.selectTrack(audioTrack)
            val writer = MediaMuxer(outputPath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = writer
            val outTrack = writer.addTrack(audioFormat!!)
            writer.start()
            val startUs = startMs * 1000L
            val endUs = endMs * 1000L
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val buffer = ByteBuffer.allocate(2 * 1024 * 1024)
            val info = MediaCodec.BufferInfo()
            var samples = 0
            while (true) {
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val timestamp = extractor.sampleTime
                if (timestamp < 0L || timestamp >= endUs) break
                if (timestamp >= startUs) {
                    info.set(0, size, timestamp - startUs, AudioSampleFlagMapper.toCodecBufferFlags(extractor.sampleFlags))
                    writer.writeSampleData(outTrack, buffer, info)
                    samples++
                }
                if (!extractor.advance()) break
            }
            require(samples > 0) { "No audio samples found in this time window." }
            writer.stop()
            writer.release()
            muxer = null
            require(target.isFile && target.length() > 0L) { "Segment output is empty." }
        } catch (error: Exception) {
            target.delete()
            throw error
        } finally {
            try { muxer?.stop() } catch (_: Exception) { }
            try { muxer?.release() } catch (_: Exception) { }
            extractor.release()
        }
    }
}
