package com.lbnstudio.app

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

enum class NotesRuntimeKind(val id:String) {
    LITERT_LM("litertlm"), LLAMA_CPP("llama_cpp");
    companion object {
        fun fromId(value:String?):NotesRuntimeKind =
            values().firstOrNull { it.id == value } ?: LITERT_LM
        fun fromFrozenId(value:String?):NotesRuntimeKind =
            values().firstOrNull { it.id == value }
                ?: throw IllegalStateException("The frozen notes runtime identity is missing or unknown. Refusing to switch engines during recovery.")
    }
}
data class NotesRuntimeAssignment(val kind:NotesRuntimeKind,val modelFile:File,val fingerprint:String)

internal fun validateFrozenRuntimeFingerprint(expected:String,actual:String) {
    require(expected.isNotBlank() && actual.isNotBlank() && expected==actual) {
        "The model assigned to this interrupted notes-generation run has changed. Restore the original model file or explicitly start a fresh notes-generation run."
    }
}

class NotesRuntimeSelection(context:Context) {
    private val app=context.applicationContext
    private val preferences=app.getSharedPreferences("lbn_notes_runtime_selection",Context.MODE_PRIVATE)
    fun selectedKind():NotesRuntimeKind=NotesRuntimeKind.fromId(preferences.getString(KEY_SELECTED,null))

    fun isReady(kind:NotesRuntimeKind):Boolean=when(kind) {
        NotesRuntimeKind.LITERT_LM -> NotesModelFiles(app).isReady()
        NotesRuntimeKind.LLAMA_CPP -> runCatching {
            val info=GgufModelFiles(app).info()
            val report=File(app.filesDir,"reports/llama-model-smoke-test-latest.txt")
            if(!report.isFile) false else {
                val content=report.readText(Charsets.UTF_8)
                content.contains("Result: PASS") && content.contains("SHA-256: ${info.sha256}")
            }
        }.getOrDefault(false)
    }

    fun setSelectedKind(kind:NotesRuntimeKind) {
        require(isReady(kind)) {
            if(kind==NotesRuntimeKind.LLAMA_CPP)
                "Import a GGUF model and pass its llama.cpp smoke test before selecting it."
            else "Import and validate a LiteRT-LM notes model first."
        }
        check(preferences.edit().putString(KEY_SELECTED,kind.id).commit()) {
            "Could not save the selected notes runtime."
        }
    }

    fun freezeForSession(sessionId:Long,freshRun:Boolean):NotesRuntimeAssignment {
        require(sessionId>0L)
        val runtimeKey="session_${sessionId}_runtime"
        val hashKey="session_${sessionId}_sha256"
        val savedRuntime=preferences.getString(runtimeKey,null)
        val savedHash=preferences.getString(hashKey,null)
        if(!freshRun && savedRuntime!=null && savedHash!=null) {
            val kind=NotesRuntimeKind.fromFrozenId(savedRuntime)
            check(isReady(kind)) { "The runtime/model assigned to this interrupted notes run is unavailable. Restore it before resuming." }
            val file=modelFile(kind);val actual=fingerprint(file)
            validateFrozenRuntimeFingerprint(savedHash,actual)
            return NotesRuntimeAssignment(kind,file,actual)
        }
        val kind=selectedKind()
        check(isReady(kind)) { "The selected notes runtime is not ready. Import and validate its model first." }
        val file=modelFile(kind);val hash=fingerprint(file)
        check(preferences.edit().putString(runtimeKey,kind.id).putString(hashKey,hash).commit()) {
            "Could not freeze the notes runtime for this lecture session."
        }
        return NotesRuntimeAssignment(kind,file,hash)
    }

    fun assignmentForSession(sessionId:Long):NotesRuntimeAssignment {
        require(sessionId>0L)
        val runtime=preferences.getString("session_${sessionId}_runtime",null)
            ?:throw IllegalStateException("No notes runtime was frozen for this lecture session. Queue a fresh notes-generation run.")
        val expected=preferences.getString("session_${sessionId}_sha256",null)
            ?:throw IllegalStateException("The frozen notes model fingerprint is missing; start a fresh notes-generation run.")
        val kind=NotesRuntimeKind.fromFrozenId(runtime)
        check(isReady(kind)) { "The runtime/model assigned to this notes run is unavailable. Restore it before resuming." }
        val file=modelFile(kind);val actual=fingerprint(file)
        validateFrozenRuntimeFingerprint(expected,actual)
        return NotesRuntimeAssignment(kind,file,actual)
    }

    private fun modelFile(kind:NotesRuntimeKind):File=when(kind) {
        NotesRuntimeKind.LITERT_LM -> NotesModelFiles(app).modelFile
        NotesRuntimeKind.LLAMA_CPP -> GgufModelFiles(app).modelFile
    }
    private fun fingerprint(file:File):String {
        val digest=MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer=ByteArray(65536)
            while(true){val count=input.read(buffer);if(count<0)break;digest.update(buffer,0,count)}
        }
        return digest.digest().joinToString(""){"%02x".format(it)}
    }
    companion object { private const val KEY_SELECTED="selected_runtime" }
}

object NotesRuntimeRouter {
    suspend fun generateBatches(
        context:Context,assignment:NotesRuntimeAssignment,prompts:List<Pair<Int,String>>,
        onStarted:suspend(Int)->Unit,onCompleted:suspend(Int,String)->Unit
    ) {
        when(assignment.kind) {
            NotesRuntimeKind.LITERT_LM -> LiteRtNotesRuntime.generateBatches(
                context,assignment.modelFile,prompts,onStarted,onCompleted)
            NotesRuntimeKind.LLAMA_CPP -> LlamaCppRuntime.generateBatches(
                assignment.modelFile,prompts,onStarted,onCompleted)
        }
    }
}
