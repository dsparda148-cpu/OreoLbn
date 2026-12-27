package com.lbnstudio.app

import android.content.Context
import android.os.SystemClock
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
enum class NotesRuntimeStage(val id:String,val promptVersion:String) {
    NOTES_GENERATION("notes_generation","notes-generation-v2"),
    SEMANTIC_AUDIT("semantic_audit","semantic-audit-v2"),
    CORRECTION("correction","correction-v2"),
    FIDELITY_REVIEW("fidelity_review","council-fidelity-v1"),
    SKEPTICAL_REVIEW("skeptical_review","council-skeptical-v1");
    companion object {
        fun fromId(value:String?):NotesRuntimeStage = values().firstOrNull { it.id==value }
            ?: throw IllegalStateException("Unknown frozen inference stage.")
    }
}
data class NotesRuntimeAssignment(
    val kind:NotesRuntimeKind,val modelFile:File,val fingerprint:String,
    val stage:NotesRuntimeStage=NotesRuntimeStage.NOTES_GENERATION
)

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

    fun freezeForStage(sessionId:Long,stage:NotesRuntimeStage,freshRun:Boolean):NotesRuntimeAssignment {
        require(sessionId>0L)
        val runtimeKey="session_${sessionId}_${stage.id}_runtime"
        val hashKey="session_${sessionId}_${stage.id}_sha256"
        val savedRuntime=preferences.getString(runtimeKey,null)
        val savedHash=preferences.getString(hashKey,null)
        if(!freshRun && savedRuntime!=null && savedHash!=null) {
            val kind=NotesRuntimeKind.fromFrozenId(savedRuntime)
            check(isReady(kind)) { "The ${stage.id} runtime/model assigned to this interrupted run is unavailable. Restore it before resuming." }
            val file=modelFile(kind);val actual=fingerprint(file)
            validateFrozenRuntimeFingerprint(savedHash,actual)
            return NotesRuntimeAssignment(kind,file,actual,stage)
        }
        val kind=selectedKind()
        check(isReady(kind)) { "The selected notes runtime is not ready. Import and validate its model first." }
        val file=modelFile(kind);val hash=fingerprint(file)
        check(preferences.edit().putString(runtimeKey,kind.id).putString(hashKey,hash).commit()) {
            "Could not freeze the ${stage.id} runtime for this lecture session."
        }
        return NotesRuntimeAssignment(kind,file,hash,stage)
    }

    fun assignmentForStage(sessionId:Long,stage:NotesRuntimeStage):NotesRuntimeAssignment {
        require(sessionId>0L)
        val runtime=preferences.getString("session_${sessionId}_${stage.id}_runtime",null)
            ?:throw IllegalStateException("No ${stage.id} runtime was frozen. Queue a new ${stage.id} run.")
        val expected=preferences.getString("session_${sessionId}_${stage.id}_sha256",null)
            ?:throw IllegalStateException("The frozen ${stage.id} model fingerprint is missing.")
        val kind=NotesRuntimeKind.fromFrozenId(runtime)
        check(isReady(kind)) { "The ${stage.id} runtime/model is unavailable. Restore it before resuming." }
        val file=modelFile(kind);val actual=fingerprint(file)
        validateFrozenRuntimeFingerprint(expected,actual)
        return NotesRuntimeAssignment(kind,file,actual,stage)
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

object LocalInferenceLedger {
    private val lock=Any()
    fun record(
        context:Context,sessionId:Long,stage:NotesRuntimeStage,assignment:NotesRuntimeAssignment,
        event:String,batchIndex:Int,promptChars:Int,outputChars:Int=0,elapsedMs:Long=0L,errorType:String?=null
    ) = runCatching {
        val row=org.json.JSONObject()
            .put("timestamp_utc_ms",System.currentTimeMillis())
            .put("session_id",sessionId)
            .put("stage",stage.id)
            .put("runtime",assignment.kind.id)
            .put("model_sha256",assignment.fingerprint)
            .put("runtime_version",when(assignment.kind) {
                NotesRuntimeKind.LITERT_LM -> "LiteRT-LM 0.16.1"
                NotesRuntimeKind.LLAMA_CPP -> LlamaCppRuntime.RUNTIME_VERSION
            })
            .put("prompt_version",stage.promptVersion)
            .put("event",event)
            .put("batch_index",batchIndex)
            .put("prompt_chars",promptChars)
            .put("output_chars",outputChars)
            .put("elapsed_ms",elapsedMs)
        if(errorType!=null)row.put("error_type",errorType)
        val directory=File(context.applicationContext.filesDir,"reports").apply{mkdirs()}
        val file=File(directory,"runtime-execution.jsonl")
        synchronized(lock) {
            java.io.FileOutputStream(file,true).use { stream ->
                stream.write((row.toString()+"\n").toByteArray(Charsets.UTF_8))
                stream.fd.sync()
            }
        }
    }
}

/** Unified local router. Ledger metadata excludes all transcript, prompt and output content. */
object NotesRuntimeRouter {
    suspend fun generateBatches(
        context:Context,assignment:NotesRuntimeAssignment,prompts:List<Pair<Int,String>>,
        onStarted:suspend(Int)->Unit,onCompleted:suspend(Int,String)->Unit,
        stage:NotesRuntimeStage=assignment.stage,sessionId:Long=-1L
    ) {
        require(stage==assignment.stage) { "The inference stage does not match its frozen runtime assignment." }
        var activeIndex:Int?=null
        var startedAt=0L
        var promptSize=0
        val wrappedStarted:suspend(Int)->Unit={index->
            onStarted(index)
            activeIndex=index
            promptSize=prompts.firstOrNull{it.first==index}?.second?.length?:0
            startedAt=SystemClock.elapsedRealtime()
            LocalInferenceLedger.record(context,sessionId,stage,assignment,"STARTED",index,promptSize)
        }
        val wrappedCompleted:suspend(Int,String)->Unit={index,raw->
            try {
                onCompleted(index,raw)
                LocalInferenceLedger.record(context,sessionId,stage,assignment,"COMPLETED",index,promptSize,raw.length,
                    (SystemClock.elapsedRealtime()-startedAt).coerceAtLeast(0L))
            } catch(error:Throwable) {
                LocalInferenceLedger.record(context,sessionId,stage,assignment,
                    if(error is kotlinx.coroutines.CancellationException) "CANCELLED" else "FAILED",
                    index,promptSize,raw.length,(SystemClock.elapsedRealtime()-startedAt).coerceAtLeast(0L),
                    error.javaClass.simpleName)
                throw error
            } finally { activeIndex=null }
        }
        try {
            when(assignment.kind) {
                NotesRuntimeKind.LITERT_LM -> LiteRtNotesRuntime.generateBatches(
                    context,assignment.modelFile,prompts,wrappedStarted,wrappedCompleted)
                NotesRuntimeKind.LLAMA_CPP -> LlamaCppRuntime.generateBatches(
                    assignment.modelFile,prompts,wrappedStarted,wrappedCompleted)
            }
        } catch(error:Throwable) {
            val index=activeIndex ?: -1
            LocalInferenceLedger.record(context,sessionId,stage,assignment,
                if(error is kotlinx.coroutines.CancellationException) "CANCELLED" else if(index<0) "RUNTIME_FAILED" else "FAILED",
                index,promptSize,0,if(startedAt==0L) 0L else (SystemClock.elapsedRealtime()-startedAt).coerceAtLeast(0L),
                error.javaClass.simpleName)
            throw error
        }
    }
}
