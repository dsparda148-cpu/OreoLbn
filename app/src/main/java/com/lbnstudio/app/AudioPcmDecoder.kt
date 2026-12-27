package com.lbnstudio.app

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteOrder
import android.os.SystemClock
import java.util.concurrent.CancellationException

/** Decodes one prepared audio chunk and converts it to 16 kHz mono float PCM. */
object AudioPcmDecoder {
    fun decode16kMono(path: String, shouldStop: () -> Boolean = { false }): FloatArray {
        require(File(path).isFile) { "Prepared audio chunk is missing." }
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(path)
            var track = -1
            var sourceFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(i)
                val mime = candidate.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    track = i
                    sourceFormat = candidate
                    break
                }
            }
            require(track >= 0 && sourceFormat != null) { "No decodable audio track found." }
            extractor.selectTrack(track)
            val inputFormat = sourceFormat ?: throw IllegalArgumentException("No audio format found.")
            val mime = inputFormat.getString(MediaFormat.KEY_MIME)!!
            val codec = MediaCodec.createDecoderByType(mime)
            decoder = codec
            codec.configure(inputFormat, null, null, 0)
            codec.start()

            var sampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var encoding = AudioFormat.ENCODING_PCM_16BIT
            var inputDone = false
            var outputDone = false
            var lastProgressAt = SystemClock.elapsedRealtime()
            val mono = FloatCollector()

            while (!outputDone) {
                if (shouldStop()) throw CancellationException("Audio decoding was interrupted.")
                if (SystemClock.elapsedRealtime()-lastProgressAt>30_000L) throw IllegalStateException("Audio decoder stalled for 30 seconds.")
                if (!inputDone) {
                    val inputIndex = codec.dequeueInputBuffer(10_000)
                    if (inputIndex >= 0) {
                        val input = codec.getInputBuffer(inputIndex)
                            ?: throw IllegalStateException("Decoder input buffer unavailable.")
                        input.clear()
                        val size = extractor.readSampleData(input, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val pts = extractor.sampleTime.coerceAtLeast(0L)
                            codec.queueInputBuffer(inputIndex, 0, size, pts, extractor.sampleFlags)
                            extractor.advance()
                            lastProgressAt = SystemClock.elapsedRealtime()
                        }
                    }
                }

                val info = MediaCodec.BufferInfo()
                val outputIndex = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outputFormat = codec.outputFormat
                        sampleRate = outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        encoding = try { outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING) }
                            catch (_: Exception) { AudioFormat.ENCODING_PCM_16BIT }
                    }
                    outputIndex >= 0 -> {
                        if (info.size > 0) {
                            val output = codec.getOutputBuffer(outputIndex)
                                ?: throw IllegalStateException("Decoder output buffer unavailable.")
                            output.order(ByteOrder.LITTLE_ENDIAN)
                            output.position(info.offset)
                            output.limit(info.offset + info.size)
                            appendMono(output, info.size, channels, encoding, mono)
                            lastProgressAt = SystemClock.elapsedRealtime()
                        }
                        outputDone = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        codec.releaseOutputBuffer(outputIndex, false)
                    }
                }
            }
            val decoded = mono.toArray()
            require(decoded.isNotEmpty()) { "Audio decoder produced no PCM samples." }
            return resample(decoded, sampleRate, TARGET_SAMPLE_RATE)
        } finally {
            try { decoder?.stop() } catch (_: Exception) { }
            try { decoder?.release() } catch (_: Exception) { }
            extractor.release()
        }
    }

    private fun appendMono(
        buffer: java.nio.ByteBuffer,
        byteCount: Int,
        channels: Int,
        encoding: Int,
        output: FloatCollector
    ) {
        require(channels > 0) { "Invalid decoded audio channel count." }
        val bytesPerSample = when (encoding) {
            AudioFormat.ENCODING_PCM_8BIT -> 1
            AudioFormat.ENCODING_PCM_16BIT -> 2
            AudioFormat.ENCODING_PCM_FLOAT, 22 -> 4
            21 -> 3
            else -> throw IllegalArgumentException("Unsupported decoded PCM encoding: " + encoding)
        }
        val frameBytes = bytesPerSample * channels
        require(byteCount % frameBytes == 0) { "Decoder returned a partial PCM frame." }
        val frames = byteCount / frameBytes
        repeat(frames) {
            var sum = 0f
            repeat(channels) {
                val sample = when (encoding) {
                    AudioFormat.ENCODING_PCM_8BIT -> ((buffer.get().toInt() and 0xff) - 128) / 128f
                    AudioFormat.ENCODING_PCM_16BIT -> buffer.short / 32768f
                    AudioFormat.ENCODING_PCM_FLOAT -> buffer.float.coerceIn(-1f, 1f)
                    21 -> {
                        val b0 = buffer.get().toInt() and 0xff
                        val b1 = buffer.get().toInt() and 0xff
                        val b2 = buffer.get().toInt()
                        var value = b0 or (b1 shl 8) or (b2 shl 16)
                        if ((value and 0x800000) != 0) value = value or -0x1000000
                        value / 8388608f
                    }
                    else -> buffer.int / 2147483648f
                }
                sum += sample
            }
            output.add(sum / channels)
        }
    }

    private fun resample(input: FloatArray, sourceRate: Int, targetRate: Int): FloatArray {
        require(sourceRate > 0) { "Invalid decoded sample rate." }
        if (sourceRate == targetRate) return input
        val count = (input.size.toLong() * targetRate / sourceRate).toInt().coerceAtLeast(1)
        val result = FloatArray(count)
        for (i in result.indices) {
            val position = i.toDouble() * sourceRate / targetRate
            val left = position.toInt().coerceIn(0, input.lastIndex)
            val right = (left + 1).coerceAtMost(input.lastIndex)
            val fraction = (position - left).toFloat()
            result[i] = input[left] * (1f - fraction) + input[right] * fraction
        }
        return result
    }

    private class FloatCollector {
        private var values = FloatArray(16_384)
        private var size = 0
        fun add(value: Float) {
            if (size == values.size) values = values.copyOf(values.size * 2)
            values[size++] = value
        }
        fun toArray() = values.copyOf(size)
    }

    const val TARGET_SAMPLE_RATE = 16_000
}
