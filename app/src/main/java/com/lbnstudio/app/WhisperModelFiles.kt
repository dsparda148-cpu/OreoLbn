package com.lbnstudio.app

import android.content.Context
import java.io.File

class WhisperModelFiles(context: Context) {
    private val directory = File(context.filesDir, "models/whisper-tiny-multilingual")
    val encoder = File(directory, ENCODER_NAME)
    val decoder = File(directory, DECODER_NAME)
    val tokens = File(directory, TOKENS_NAME)

    fun isReady(): Boolean =
        encoder.isFile && encoder.length() > 0L &&
            decoder.isFile && decoder.length() > 0L &&
            tokens.isFile && tokens.length() > 0L

    fun install(sourceFiles: Map<String, File>) {
        require(sourceFiles.keys.containsAll(listOf(ENCODER_NAME, DECODER_NAME, TOKENS_NAME))) {
            "Select all three model files: encoder, decoder and tokens."
        }
        directory.mkdirs()
        val staging = File(directory, ".incoming").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            for (name in listOf(ENCODER_NAME, DECODER_NAME, TOKENS_NAME)) {
                val source = sourceFiles[name]!!
                require(source.isFile && source.length() > 0L) { "Model file is empty: " + name }
                source.copyTo(File(staging, name), overwrite = true)
            }
            for (name in listOf(ENCODER_NAME, DECODER_NAME, TOKENS_NAME)) {
                val staged = File(staging, name)
                val target = File(directory, name)
                if (target.exists() && !target.delete()) throw IllegalStateException("Cannot replace model file: " + name)
                if (!staged.renameTo(target)) throw IllegalStateException("Cannot install model file: " + name)
            }
        } finally {
            staging.deleteRecursively()
        }
        check(isReady()) { "Model installation did not complete." }
    }

    companion object {
        const val ENCODER_NAME = "tiny-encoder.int8.onnx"
        const val DECODER_NAME = "tiny-decoder.int8.onnx"
        const val TOKENS_NAME = "tiny-tokens.txt"
    }
}
