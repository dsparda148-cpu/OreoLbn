package com.lbnstudio.app

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

data class CouncilModelEntry(val id: String, val displayName: String, val file: File)

/** Private registry for distinct, user-imported local council models. */
class CouncilModelRegistry(context: Context) {
    private val appContext = context.applicationContext
    private val directory = File(appContext.filesDir, "models/council").apply { mkdirs() }

    fun councilModels(): List<CouncilModelEntry> {
        val entries = mutableListOf<CouncilModelEntry>()
        val primary = NotesModelFiles(appContext).modelFile
        if (primary.isFile && primary.length() > 0L) {
            entries += CouncilModelEntry("notes-primary-${sha256(primary)}", "Notes model", primary)
        }
        directory.listFiles()?.filter {
            it.isFile && it.name.endsWith(MODEL_SUFFIX) && it.length() > 0L
        }?.sortedBy { it.name }?.forEach { file ->
            entries += CouncilModelEntry(file.nameWithoutExtension, displayName(file), file)
        }
        return entries.distinctBy { it.file.canonicalPath }
    }

    /** A model is activated only after a local LiteRT-LM inference smoke test. */
    fun install(source: File, originalName: String): CouncilModelEntry {
        require(source.isFile && source.length() > 0L) { "Selected council model is empty." }
        val digest = sha256(source)
        require(councilModels().none { sha256(it.file) == digest }) {
            "This exact model is already installed. Choose a different model file for the second reviewer."
        }
        val safeName = originalName.substringBeforeLast('.', originalName)
            .replace(Regex("[^A-Za-z0-9_-]+"), "-").trim('-').take(36)
            .ifBlank { "reviewer-model" }
        val target = File(directory, "$safeName-$digest.litertlm")
        val staged = File(directory, ".$safeName-$digest.incoming")
        staged.delete()
        FileInputStream(source).use { input ->
            FileOutputStream(staged).use { output ->
                input.copyTo(output)
                output.fd.sync()
            }
        }
        try {
            LiteRtNotesRuntime.validate(appContext, staged)
            check(staged.renameTo(target)) { "Could not activate the additional council model." }
        } catch (error: Exception) {
            staged.delete()
            throw error
        }
        return CouncilModelEntry(target.nameWithoutExtension, safeName, target)
    }

    private fun displayName(file: File): String =
        file.nameWithoutExtension.substringBeforeLast('-').replace('-', ' ').ifBlank { "Council reviewer" }

    fun fingerprint(file: File): String = sha256(file)

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object { private const val MODEL_SUFFIX = ".litertlm" }
}
