package com.lbnstudio.app

import android.media.MediaCodec
import android.media.MediaExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class AudioSampleFlagMapperTest {
    @Test fun syncSampleBecomesCodecKeyFrameFlag() {
        assertEquals(
            MediaCodec.BUFFER_FLAG_KEY_FRAME,
            AudioSampleFlagMapper.toCodecBufferFlags(MediaExtractor.SAMPLE_FLAG_SYNC)
        )
    }

    @Test fun partialSampleFlagIsPreservedInCodecNamespace() {
        assertEquals(
            MediaCodec.BUFFER_FLAG_PARTIAL_FRAME,
            AudioSampleFlagMapper.toCodecBufferFlags(MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME)
        )
    }

    @Test fun combinedSupportedFlagsAreMappedIndependently() {
        assertEquals(
            MediaCodec.BUFFER_FLAG_KEY_FRAME or MediaCodec.BUFFER_FLAG_PARTIAL_FRAME,
            AudioSampleFlagMapper.toCodecBufferFlags(
                MediaExtractor.SAMPLE_FLAG_SYNC or MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME
            )
        )
    }

    @Test fun clearSampleWithoutFlagsRemainsUnflagged() {
        assertEquals(0, AudioSampleFlagMapper.toCodecBufferFlags(0))
    }

    @Test fun encryptedSamplesAreRejectedInsteadOfSilentlyCorrupted() {
        try {
            AudioSampleFlagMapper.toCodecBufferFlags(MediaExtractor.SAMPLE_FLAG_ENCRYPTED)
            fail("Encrypted samples must not enter the clear-audio muxing path.")
        } catch (_: IllegalArgumentException) {
            // Expected: this path does not preserve per-sample crypto metadata.
        }
    }

    @Test fun unknownSampleFlagsAreRejected() {
        try {
            AudioSampleFlagMapper.toCodecBufferFlags(1 shl 20)
            fail("Unknown flags must not be passed into MediaCodec.BufferInfo.")
        } catch (_: IllegalArgumentException) {
            // Expected: keep the extractor/codec flag namespaces explicit.
        }
    }
}
