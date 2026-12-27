package com.lbnstudio.app

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Owns the private, user-imported LiteRT-LM model file. */
class NotesModelFiles(context: Context) {
    private val appContext = context.applicationContext
    private val directory = File(appContext.filesDir, "models/notes").apply { mkdirs() }
    val modelFile: File get() = File(directory, MODEL_FILE_NAME)

    fun isReady(): Boolean = modelFile.isFile && modelFile.length() > 0L

    /** Validates actual local inference before atomically activating the imported model. */
    fun install(source: File) {
        require(source.isFile && source.length() > 0L) { "Selected model file is empty." }
        val staged = File(directory, MODEL_FILE_NAME + ".incoming")
        val backup = File(directory, MODEL_FILE_NAME + ".previous")
        staged.delete()
        FileInputStream(source).use { input ->
            FileOutputStream(staged).use { output -> input.copyTo(output); output.fd.sync() }
        }
        try {
            LiteRtNotesRuntime.validate(appContext, staged)
            backup.delete()
            if (modelFile.exists() && !modelFile.renameTo(backup)) {
                throw IllegalStateException("Could not preserve the previous notes model.")
            }
            if (!staged.renameTo(modelFile)) {
                if (backup.exists()) backup.renameTo(modelFile)
                throw IllegalStateException("Could not activate the imported notes model.")
            }
            backup.delete()
        } catch (error: Exception) {
            staged.delete()
            if (!modelFile.exists() && backup.exists()) backup.renameTo(modelFile)
            throw error
        }
    }

    companion object { const val MODEL_FILE_NAME = "notes-model.litertlm" }
}

/** Sequential CPU runtime. Engines are closed after each task to release native memory. */
object LiteRtNotesRuntime {
    private const val SYSTEM_INSTRUCTION =
        "You are LBN Studio's private offline lecture-notes engine. Use only supplied source material."

    suspend fun generateBatches(
        context: Context,
        modelFile: File,
        prompts: List<Pair<Int, String>>,
        onStarted: suspend (Int) -> Unit,
        onCompleted: suspend (Int, String) -> Unit
    ) = withContext(Dispatchers.IO) {
        require(modelFile.isFile && modelFile.length() > 0L) { "No valid LiteRT-LM model file was found." }
        val config = EngineConfig(
            modelPath = modelFile.absolutePath,
            backend = Backend.CPU(),
            cacheDir = context.cacheDir.absolutePath
        )
        Engine(config).use { engine ->
            engine.initialize()
            for ((index, prompt) in prompts) {
                onStarted(index)
                engine.createConversation(
                    ConversationConfig(systemInstruction = Contents.of(SYSTEM_INSTRUCTION))
                ).use { conversation ->
                    val response = conversation.sendMessage(prompt).toString()
                    check(response.isNotBlank()) { "The notes model returned an empty batch." }
                    onCompleted(index, response)
                }
            }
        }
    }

    fun validate(context: Context, modelFile: File): String {
        require(modelFile.isFile && modelFile.length() > 0L) { "No valid LiteRT-LM model file was found." }
        val config = EngineConfig(
            modelPath = modelFile.absolutePath,
            backend = Backend.CPU(),
            cacheDir = context.cacheDir.absolutePath
        )
        Engine(config).use { engine ->
            engine.initialize()
            engine.createConversation(
                ConversationConfig(systemInstruction = Contents.of(SYSTEM_INSTRUCTION))
            ).use { conversation ->
                val response = conversation.sendMessage("Reply with a short model readiness confirmation.")
                return response.toString().trim().ifBlank {
                    throw IllegalStateException("The model loaded but returned an empty response.")
                }
            }
        }
    }
}
