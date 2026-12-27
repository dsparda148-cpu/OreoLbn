package com.lbnstudio.app

import android.content.Context
import java.io.File

class WhisperModelFiles(context: Context) {
    private val directory=File(context.filesDir,"models/whisper-tiny-multilingual")
    val encoder=File(directory,ENCODER_NAME)
    val decoder=File(directory,DECODER_NAME)
    val tokens=File(directory,TOKENS_NAME)

    fun isReady(): Boolean =
        encoder.isFile && encoder.length()>0L &&
        decoder.isFile && decoder.length()>0L &&
        tokens.isFile && tokens.length()>0L

    /** Stage all weights, then switch the whole model directory or restore the old one. */
    fun install(sourceFiles: Map<String,File>) {
        val required=listOf(ENCODER_NAME,DECODER_NAME,TOKENS_NAME)
        require(sourceFiles.keys.containsAll(required)) { "Select all three model files: encoder, decoder and tokens." }
        val parent=directory.parentFile ?: throw IllegalStateException("Model directory has no parent.")
        check(parent.mkdirs() || parent.isDirectory) { "Cannot create private model directory." }
        val staging=File(parent,".whisper-tiny-multilingual.incoming")
        val backup=File(parent,".whisper-tiny-multilingual.previous")
        staging.deleteRecursively()
        backup.deleteRecursively()
        check(staging.mkdirs()) { "Cannot create model staging directory." }
        try {
            for (name in required) {
                val source=sourceFiles[name]!!
                require(source.isFile && source.length()>0L) { "Model file is empty: "+name }
                source.copyTo(File(staging,name),overwrite=true)
            }
            for (name in required) check(File(staging,name).length()>0L) { "Staged model file is empty: "+name }
            var previousMoved=false
            if (directory.exists()) {
                check(directory.renameTo(backup)) { "Could not preserve the currently installed model." }
                previousMoved=true
            }
            try {
                check(staging.renameTo(directory)) { "Could not activate staged model." }
                check(isReady()) { "Installed model failed integrity check." }
                backup.deleteRecursively()
            } catch (error: Exception) {
                directory.deleteRecursively()
                if (previousMoved && backup.exists()) {
                    check(backup.renameTo(directory)) { "New model failed and previous model could not be restored." }
                }
                throw error
            }
        } finally {
            staging.deleteRecursively()
        }
    }

    companion object {
        const val ENCODER_NAME="tiny-encoder.int8.onnx"
        const val DECODER_NAME="tiny-decoder.int8.onnx"
        const val TOKENS_NAME="tiny-tokens.txt"
    }
}
