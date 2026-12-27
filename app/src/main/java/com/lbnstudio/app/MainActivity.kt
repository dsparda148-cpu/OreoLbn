package com.lbnstudio.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var db: LectureDatabase
    private val io = Executors.newSingleThreadExecutor()
    private var targetSession: Long? = null
    @Volatile private var importingSession: Long? = null
    private val pickerCode = 4102
    private val modelPickerCode = 4103
    private val notesModelPickerCode = 4104
    private val exportPickerCode = 4105
    private val councilModelPickerCode = 4106
    private val ggufModelPickerCode = 4107
    private var pendingExportBytes: ByteArray? = null
    private var pendingExportMime: String? = null
    private var pendingExportName: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = LectureDatabase(this)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            webViewClient = WebViewClient()
            addJavascriptInterface(Bridge(), "LBN")
        }
        setContentView(web)
        web.loadUrl("file:///android_asset/index.html")
    }

    override fun onResume() {
        super.onResume()
        if (::web.isInitialized) refreshSessions()
    }

    inner class Bridge {
        @JavascriptInterface fun createSession(title: String) {
            io.execute {
                val id = db.createSession(title)
                runOnUiThread {
                    web.evaluateJavascript("window.sessionCreated && window.sessionCreated($id)", null)
                    refreshSessions()
                }
            }
        }

        @JavascriptInterface fun chooseAudio(id: Long) {
            runOnUiThread {
                if (db.status(id) != "OPEN") { notice("This session is closed."); return@runOnUiThread }
                if (targetSession != null || importingSession != null) {
                    notice("Finish the current audio selection/import first.")
                    return@runOnUiThread
                }
                targetSession = id
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "audio/*"
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
                startActivityForResult(intent, pickerCode)
            }
        }

        @JavascriptInterface fun finishSession(id: Long) {
            if (targetSession == id || importingSession == id) {
                runOnUiThread { notice("Wait until audio import has finished.") }
                return
            }
            io.execute {
                val ok = db.finish(id)
                runOnUiThread {
                    notice(if (ok) "Lecture intake marked ready." else "Add at least one valid audio file before finishing.")
                    refreshSessions()
                }
            }
        }

        @JavascriptInterface fun prepareTranscription(id: Long) {
            if (importingSession == id || targetSession == id) {
                runOnUiThread { notice("Wait until audio import has finished.") }
                return
            }
            if (db.status(id) != "READY") {
                runOnUiThread { notice("Finish audio intake first.") }
                return
            }
            val request = OneTimeWorkRequestBuilder<PrepareTranscriptionWorker>()
                .setInputData(Data.Builder().putLong(PrepareTranscriptionWorker.KEY_SESSION_ID, id).build())
                .build()
            WorkManager.getInstance(this@MainActivity).enqueueUniqueWork(
                "lbn-prepare-session-" + id, ExistingWorkPolicy.KEEP, request
            )
            runOnUiThread {
                notice("Local audio chunk preparation queued. Refresh the session list shortly.")
                refreshSessions()
            }
        }

        @JavascriptInterface fun installNotesModel() {
            runOnUiThread {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }
                startActivityForResult(intent, notesModelPickerCode)
            }
        }

        @JavascriptInterface fun isNotesModelReady(): Boolean =
            NotesModelFiles(this@MainActivity).isReady()

        @JavascriptInterface fun getRuntimeExecutionLedgerJson():String = try {
            val file=File(filesDir,"reports/runtime-execution.jsonl")
            val entries=JSONArray()
            var total=0
            val tail=java.util.ArrayDeque<String>()
            if(file.isFile) file.forEachLine { line ->
                total++
                if(tail.size>=100)tail.removeFirst()
                tail.addLast(line)
            }
            tail.forEach { line -> runCatching { entries.put(JSONObject(line)) } }
            JSONObject().put("entries",entries).put("totalAvailable",total).toString()
        } catch(error:Exception) {
            JSONObject().put("entries",JSONArray()).put("error",error.message ?: "Could not read local execution log.").toString()
        }

        @JavascriptInterface fun getNotesRuntimeJson():String {
            val selection=NotesRuntimeSelection(this@MainActivity)
            return JSONObject().put("selected",selection.selectedKind().id)
                .put("litertReady",selection.isReady(NotesRuntimeKind.LITERT_LM))
                .put("llamaReady",selection.isReady(NotesRuntimeKind.LLAMA_CPP)).toString()
        }

        @JavascriptInterface fun setNotesRuntime(runtimeId:String):Boolean = try {
            val kind=NotesRuntimeKind.fromId(runtimeId)
            require(kind.id==runtimeId) { "Unknown notes runtime." }
            NotesRuntimeSelection(this@MainActivity).setSelectedKind(kind)
            true
        } catch(error:Exception) {
            runOnUiThread { notice(error.message ?: "Could not select notes runtime.") }
            false
        }

        @JavascriptInterface fun installGgufModel() {
            runOnUiThread {
                val intent=Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type="application/octet-stream" }
                startActivityForResult(intent,ggufModelPickerCode)
            }
        }
        @JavascriptInterface fun testGgufModel() {
            if(!GgufModelFiles(this@MainActivity).isReady()){runOnUiThread{notice("Import a GGUF model first.")};return}
            val req=OneTimeWorkRequestBuilder<LlamaModelSmokeTestWorker>().build()
            WorkManager.getInstance(this@MainActivity).enqueueUniqueWork(LlamaModelSmokeTestWorker.UNIQUE_WORK,ExistingWorkPolicy.REPLACE,req)
            runOnUiThread{notice("llama.cpp test queued. Loading may use substantial memory; begin with a small quantized model.")}
        }
        @JavascriptInterface fun viewGgufModelReport() {
            io.execute {
                val f=File(filesDir,"reports/llama-model-smoke-test-latest.txt")
                val value=if(f.isFile)f.readText(Charsets.UTF_8)else"No llama.cpp test report yet."
                runOnUiThread{web.evaluateJavascript("window.renderGgufModelReport && window.renderGgufModelReport("+JSONObject.quote(value)+")",null)}
            }
        }
        @JavascriptInterface fun installCouncilModel() {
            runOnUiThread {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }
                startActivityForResult(intent, councilModelPickerCode)
            }
        }

        @JavascriptInterface fun getCouncilModelCount(): Int =
            CouncilModelRegistry(this@MainActivity).councilModels().size

        @JavascriptInterface fun getCouncilModelsJson(): String {
            val models = CouncilModelRegistry(this@MainActivity).councilModels()
            val assignment = CouncilModelSelection(this@MainActivity).current(models)
            val array = JSONArray()
            models.forEach { model ->
                array.put(JSONObject()
                    .put("id", model.id)
                    .put("name", model.displayName)
                    .put("sizeBytes", model.file.length()))
            }
            return JSONObject()
                .put("models", array)
                .put("fidelityModelId", assignment?.fidelityModelId ?: "")
                .put("criticalModelId", assignment?.criticalModelId ?: "")
                .toString()
        }

        @JavascriptInterface fun setCouncilModels(fidelityModelId: String, criticalModelId: String): Boolean {
            return try {
                val models = CouncilModelRegistry(this@MainActivity).councilModels()
                CouncilModelSelection(this@MainActivity)
                    .setCurrent(models, fidelityModelId, criticalModelId)
                runOnUiThread {
                    notice("Council reviewer assignments saved. Interrupted sessions retain their original model pair.")
                    web.evaluateJavascript("window.refreshCouncilModels && window.refreshCouncilModels()", null)
                }
                true
            } catch (error: Exception) {
                runOnUiThread { notice(error.message ?: "Could not save council model assignments.") }
                false
            }
        }

        @JavascriptInterface fun runModelBenchmark() {
            val request = OneTimeWorkRequestBuilder<ModelBenchmarkWorker>().build()
            WorkManager.getInstance(this@MainActivity).enqueueUniqueWork(
                "lbn-model-benchmark", ExistingWorkPolicy.KEEP, request
            )
            runOnUiThread { notice("Synthetic local benchmark queued. It may take time, battery and memory; models run sequentially.") }
        }

        @JavascriptInterface fun viewModelBenchmarkReport() {
            io.execute {
                val file = File(filesDir, "reports/model-benchmark-latest.json")
                val content = if (file.isFile) file.readText(Charsets.UTF_8)
                    else "No benchmark report is available. Run the opt-in benchmark first."
                runOnUiThread {
                    web.evaluateJavascript("window.renderModelBenchmarkReport && window.renderModelBenchmarkReport(" +
                        JSONObject.quote(content) + ")", null)
                }
            }
        }

        @JavascriptInterface fun installModel() {
            runOnUiThread {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
                startActivityForResult(intent, modelPickerCode)
            }
        }

        @JavascriptInterface fun isModelReady(): Boolean = WhisperModelFiles(this@MainActivity).isReady()

        @JavascriptInterface fun transcribeSession(id: Long) {
            if (!WhisperModelFiles(this@MainActivity).isReady()) {
                runOnUiThread { notice("Install the offline Whisper model first.") }
                return
            }
            val state = db.jobState(id)
            if (state != "AUDIO_READY" && state != "TRANSCRIPTION_FAILED" && state != "TRANSCRIPTION_PAUSED") {
                runOnUiThread { notice("Prepare audio chunks first. Current state: " + (state ?: "not prepared")) }
                return
            }
            val request = OneTimeWorkRequestBuilder<TranscribeSessionWorker>()
                .setInputData(Data.Builder().putLong(TranscribeSessionWorker.KEY_SESSION_ID, id).build())
                .build()
            WorkManager.getInstance(this@MainActivity).enqueueUniqueWork(
                "lbn-transcribe-session-" + id, ExistingWorkPolicy.KEEP, request
            )
            runOnUiThread { notice("Offline transcription queued. You can leave the app; processing is recoverable.") }
            refreshSessions()
        }

        @JavascriptInterface fun viewTranscript(id: Long) {
            io.execute {
                val content = db.transcriptText(id)
                runOnUiThread {
                    web.evaluateJavascript("window.renderTranscript && window.renderTranscript(" + JSONObject.quote(content) + ")", null)
                }
            }
        }

        @JavascriptInterface fun structureTranscript(id: Long) {
            val state = db.jobState(id)
            if (state != "TRANSCRIPTION_READY" && state != "STRUCTURE_FAILED" && state != "STRUCTURE_READY") {
                runOnUiThread { notice("Complete transcription before structuring the transcript.") }
                return
            }
            val request = OneTimeWorkRequestBuilder<StructureTranscriptWorker>()
                .setInputData(Data.Builder().putLong(StructureTranscriptWorker.KEY_SESSION_ID, id).build())
                .build()
            WorkManager.getInstance(this@MainActivity).enqueueUniqueWork(
                "lbn-structure-session-" + id, ExistingWorkPolicy.KEEP, request
            )
            runOnUiThread {
                notice("Transcript structure pass queued locally.")
                refreshSessions()
            }
        }

        @JavascriptInterface fun viewStructure(id: Long) {
            io.execute {
                val content = db.transcriptStructure(id).joinToString("\n\n") { unit ->
                    val sources = unit.sourceChunkIds.joinToString(",")
                    "[Block ${unit.ordinal + 1} | Audio ${unit.audioPartPosition} | " +
                        "${unit.startMs}–${unit.endMs} ms | source chunks: $sources]" +
                        (if (unit.flags.isEmpty()) "" else " [${unit.flags.joinToString()}]") +
                        "\n" + unit.text
                }
                runOnUiThread {
                    web.evaluateJavascript("window.renderStructure && window.renderStructure(" + JSONObject.quote(content) + ")", null)
                }
            }
        }

        @JavascriptInterface fun generateNotes(id: Long) {
            val state = db.jobState(id)
            if (state != "STRUCTURE_READY" && state != "NOTES_FAILED" && state != "NOTES_PAUSED" && state != "NOTES_READY" && state != "NOTES_AUDIT_FAILED" && state != "NOTES_AUDIT_PAUSED") {
                runOnUiThread { notice("Build transcript structure before generating notes.") }
                return
            }
            try {
                NotesRuntimeSelection(this@MainActivity).freezeForSession(id,freshRun=state=="NOTES_READY")
            } catch(error:Exception) {
                runOnUiThread { notice(error.message ?: "Selected notes runtime is not ready.") }
                return
            }
            val request = OneTimeWorkRequestBuilder<NotesGenerationWorker>()
                .setInputData(Data.Builder().putLong(NotesGenerationWorker.KEY_SESSION_ID, id).build())
                .build()
            WorkManager.getInstance(this@MainActivity).enqueueUniqueWork(
                "lbn-notes-session-" + id, ExistingWorkPolicy.KEEP, request
            )
            runOnUiThread {
                notice("Private on-device note generation queued.")
                refreshSessions()
            }
        }


        @JavascriptInterface fun auditNotes(id: Long) {
            val selection = NotesRuntimeSelection(this@MainActivity)
            if (!selection.isReady(selection.selectedKind())) {
                runOnUiThread { notice("Import and validate the selected local notes model first.") }
                return
            }
            if (db.notesMarkdown(id) == null) {
                runOnUiThread { notice("Generate complete notes before running the omission audit.") }
                return
            }
            val request = OneTimeWorkRequestBuilder<NotesAuditWorker>()
                .setInputData(Data.Builder().putLong(NotesAuditWorker.KEY_SESSION_ID, id).build())
                .build()
            WorkManager.getInstance(this@MainActivity).enqueueUniqueWork(
                "lbn-audit-session-" + id, ExistingWorkPolicy.KEEP, request
            )
            runOnUiThread {
                notice("Independent local omission audit queued. It will compare every transcript block with its linked notes.")
                refreshSessions()
            }
        }


        @JavascriptInterface fun runNoteCouncil(id: Long) {
            val availableModels = CouncilModelRegistry(this@MainActivity).councilModels()
            if (availableModels.size < 2 ||
                CouncilModelSelection(this@MainActivity).current(availableModels) == null) {
                runOnUiThread { notice("Install and assign two different local .litertlm models before running the council.") }
                return
            }
            if (db.notesMarkdown(id) == null) { runOnUiThread { notice("Generate complete notes before running the council.") }; return }
            val request = OneTimeWorkRequestBuilder<NotesCouncilWorker>()
                .setInputData(Data.Builder().putLong(NotesCouncilWorker.KEY_SESSION_ID, id).build()).build()
            WorkManager.getInstance(this@MainActivity).enqueueUniqueWork(
                "lbn-council-session-" + id, ExistingWorkPolicy.KEEP, request
            )
            runOnUiThread { notice("Two separate local review passes queued. The council will report overlapping concerns and disagreements without changing your notes."); refreshSessions() }
        }


        @JavascriptInterface fun exportNoteCouncil(id: Long) {
            io.execute {
                val content=db.noteCouncilReportMarkdown(id)
                if(content==null){runOnUiThread{notice("Run the independent review council before exporting its report.")};return@execute}
                val base=safeExportName(db.sessions().firstOrNull{it.id==id}?.title?:"Lecture")
                launchExport(content.toByteArray(Charsets.UTF_8),"text/markdown",base+"_Model_Council_Review.md")
            }
        }

        @JavascriptInterface fun viewNoteCouncil(id: Long) {
            io.execute {
                val content = db.noteCouncilReportMarkdown(id) ?: "No completed model-council report is available yet."
                runOnUiThread {
                    web.evaluateJavascript("window.renderAudit && window.renderAudit(" + JSONObject.quote(content) + ")", null)
                }
            }
        }

        @JavascriptInterface fun viewSemanticAudit(id: Long) {
            io.execute {
                val content = db.semanticAuditMarkdown(id) ?: "No completed semantic audit is available yet."
                runOnUiThread {
                    web.evaluateJavascript("window.renderAudit && window.renderAudit(" + JSONObject.quote(content) + ")", null)
                }
            }
        }

        @JavascriptInterface fun exportSemanticAudit(id: Long) {
            io.execute {
                val content = db.semanticAuditMarkdown(id)
                if (content == null) {
                    runOnUiThread { notice("Run the semantic omission audit before exporting its report.") }
                    return@execute
                }
                val base = safeExportName(db.sessions().firstOrNull { it.id == id }?.title ?: "Lecture")
                launchExport(content.toByteArray(Charsets.UTF_8), "text/markdown", base + "_Semantic_Audit.md")
            }
        }

        @JavascriptInterface fun viewNotes(id: Long) {
            io.execute {
                val content = db.notesMarkdown(id) ?: "No completed notes are available for this lecture."
                runOnUiThread {
                    web.evaluateJavascript("window.renderNotes && window.renderNotes(" + JSONObject.quote(content) + ")", null)
                }
            }
        }

        @JavascriptInterface fun generateCorrectionSuggestions(id: Long) {
            val selection = NotesRuntimeSelection(this@MainActivity)
            if (!selection.isReady(selection.selectedKind())) { notice("Import and validate the selected local notes model first."); return }
            io.execute {
                try {
                    check(db.semanticAuditMarkdown(id) != null) { "Run the semantic omission audit before requesting suggestions." }
                    check(db.noteCorrectionTasks(id).isNotEmpty()) { "The latest audit has no actionable findings." }
                    val request = OneTimeWorkRequestBuilder<NoteCorrectionsWorker>()
                        .setInputData(Data.Builder().putLong(NoteCorrectionsWorker.KEY_SESSION_ID, id).build()).build()
                    WorkManager.getInstance(this@MainActivity).enqueueUniqueWork(
                        "lbn-corrections-session-" + id, ExistingWorkPolicy.REPLACE, request)
                    runOnUiThread { notice("Local correction suggestions queued. Nothing changes until you approve it.") }
                } catch (error: Exception) { runOnUiThread { notice(error.message ?: "Could not prepare correction suggestions.") } }
            }
        }

        @JavascriptInterface fun viewCorrectionSuggestions(id: Long) {
            io.execute {
                val json = db.noteCorrectionProposalsJson(id)
                runOnUiThread {
                    web.evaluateJavascript("window.renderCorrectionProposals && window.renderCorrectionProposals(" +
                        JSONObject.quote(json) + "," + id + ")", null)
                }
            }
        }

        @JavascriptInterface fun reviewCorrectionSuggestion(id: Long, proposalId: Long, accept: Boolean) {
            io.execute {
                try {
                    val reviewed = db.reviewNoteCorrection(id, proposalId, accept)
                    runOnUiThread {
                        notice(if (reviewed && accept) "Correction accepted. Source provenance is retained; rerun the omission audit."
                            else if (reviewed) "Suggestion rejected. Notes remain unchanged."
                            else "Suggestion is stale or already reviewed; reload suggestions.")
                        viewCorrectionSuggestions(id)
                        refreshSessions()
                    }
                } catch (error: Exception) { runOnUiThread { notice(error.message ?: "Could not review this suggestion.") } }
            }
        }


        @JavascriptInterface fun viewNoteEvidence(id: Long) {
            io.execute { val sections=db.noteSectionsJson(id);runOnUiThread {
                if(sections==null)notice("No completed note sections are available.")
                else web.evaluateJavascript("window.renderNoteEvidence && window.renderNoteEvidence("+JSONObject.quote(sections)+","+id+")",null)
            }}
        }
        @JavascriptInterface fun viewNoteRevisionHistory(id: Long,ordinal: Int) {
            io.execute { val history=db.noteRevisionHistoryJson(id,ordinal);runOnUiThread {
                web.evaluateJavascript("window.renderRevisionHistory && window.renderRevisionHistory("+JSONObject.quote(history)+","+ordinal+")",null)
            }}
        }
        @JavascriptInterface fun viewNoteSourceEvidence(id: Long,ordinal: Int) {
            io.execute { val evidence=db.noteSectionTraceabilityMarkdown(id,ordinal);runOnUiThread {
                web.evaluateJavascript("window.renderSourceEvidence && window.renderSourceEvidence("+JSONObject.quote(evidence)+")",null)
            }}
        }
        @JavascriptInterface fun restoreNoteRevision(id: Long,revisionId: Long,targetSide: Int) {
            io.execute { try { val restored=db.restoreNoteRevision(id,revisionId,targetSide);runOnUiThread {
                notice(if(restored)"Revision restored as a new reversible change. The old audit was invalidated; rerun it." else "That revision is unavailable or already matches the current section.")
                viewNoteEvidence(id);refreshSessions()
            }}catch(error:Exception){runOnUiThread{notice(error.message?:"Could not restore this revision.")}}}
        }
        @JavascriptInterface fun exportFinalVerificationReport(id: Long) {
            io.execute {
                val title=db.sessions().firstOrNull{it.id==id}?.title?:"Lecture"
                val report=db.finalVerificationReportMarkdown(id,title)
                if(report==null){runOnUiThread{notice("Final report unavailable: rerun the omission audit after the latest note edits.")};return@execute}
                launchExport(report.toByteArray(Charsets.UTF_8),"text/markdown",safeExportName(title)+"_Final_Verification_Provenance.md")
            }
        }

        @JavascriptInterface fun editNotes(id: Long) {
            io.execute {
                val sections = db.noteSectionsJson(id)
                runOnUiThread {
                    if (sections == null) notice("No editable note sections are available.")
                    else web.evaluateJavascript("window.renderNoteEditor && window.renderNoteEditor(" + JSONObject.quote(sections) + "," + id + ")", null)
                }
            }
        }

        @JavascriptInterface fun saveNoteSection(id: Long, ordinal: Int, heading: String, content: String) {
            io.execute {
                try {
                    val saved = db.updateNoteSection(id, ordinal, heading, content)
                    val markdown = db.notesMarkdown(id)
                    runOnUiThread {
                        if (saved) {
                            notice("Section saved. The previous semantic audit was invalidated; rerun it after your review.")
                            if (markdown != null) web.evaluateJavascript("window.renderNotes && window.renderNotes(" + JSONObject.quote(markdown) + ")", null)
                            editNotes(id)
                            refreshSessions()
                        } else notice("That note section could not be found.")
                    }
                } catch (error: Exception) { runOnUiThread { notice(error.message ?: "Could not save the note section.") } }
            }
        }

        @JavascriptInterface fun exportNotes(id: Long, format: String) {
            io.execute {
                val markdown = db.notesMarkdown(id)
                if (markdown == null) {
                    runOnUiThread { notice("Generate complete notes before exporting them.") }
                    return@execute
                }
                val session = db.sessions().firstOrNull { it.id == id }
                val base = safeExportName(session?.title ?: "Lecture")
                val isPdf = format.equals("pdf", true)
                val isDocx = format.equals("docx", true)
                val title = session?.title ?: "Lecture Notes"
                val bytes = when { isPdf -> LbnPdfExporter.render(title, markdown); isDocx -> LbnDocxExporter.render(title, markdown); else -> markdown.toByteArray(Charsets.UTF_8) }
                val mime = when { isPdf -> "application/pdf"; isDocx -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"; else -> "text/markdown" }
                launchExport(bytes, mime, base + when { isPdf -> ".pdf"; isDocx -> ".docx"; else -> ".md" })
            }
        }

        @JavascriptInterface fun exportTranscript(id: Long) {
            io.execute {
                val content = db.transcriptText(id)
                if (content.isBlank()) {
                    runOnUiThread { notice("No transcript is available to export.") }
                    return@execute
                }
                val base = safeExportName(db.sessions().firstOrNull { it.id == id }?.title ?: "Lecture")
                launchExport(content.toByteArray(Charsets.UTF_8), "text/plain", base + "_Transcript.txt")
            }
        }

        @JavascriptInterface fun exportCoverageAudit(id: Long) {
            io.execute {
                val report = db.coverageAuditMarkdown(id)
                val base = safeExportName(db.sessions().firstOrNull { it.id == id }?.title ?: "Lecture")
                launchExport(report.toByteArray(Charsets.UTF_8), "text/markdown", base + "_Coverage_Audit.md")
            }
        }

        @JavascriptInterface fun refresh() = refreshSessions()
    }

    @Deprecated("Activity Result API migration is scheduled")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == exportPickerCode) {
            val bytes = pendingExportBytes
            pendingExportBytes = null
            val mime = pendingExportMime
            pendingExportMime = null
            pendingExportName = null
            val destination = data?.data
            if (resultCode != RESULT_OK || destination == null || bytes == null) return
            io.execute {
                try {
                    contentResolver.openOutputStream(destination, "w")?.use { it.write(bytes); it.flush() }
                        ?: throw IllegalStateException("Could not open the selected export destination.")
                    runOnUiThread { notice("Export saved successfully.") }
                } catch (error: Exception) {
                    runOnUiThread { notice(error.message ?: "Export failed.") }
                }
            }
            return
        }
        if (requestCode == notesModelPickerCode) {
            if (resultCode != RESULT_OK || data?.data == null) return
            val uri = data.data!!
            io.execute {
                val staging = File(cacheDir, "lbn-notes-model-import.tmp")
                try {
                    contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(staging).use { output -> input.copyTo(output); output.fd.sync() }
                    } ?: throw IllegalStateException("Could not read the selected model file.")
                    NotesModelFiles(this).install(staging)
                    runOnUiThread {
                        notice("Offline notes model installed and inference-tested.")
                        web.evaluateJavascript("window.renderNotesModelStatus && window.renderNotesModelStatus(true)", null)
                    }
                } catch (error: Exception) {
                    runOnUiThread { notice(error.message ?: "Notes model installation failed.") }
                } finally { staging.delete() }
            }
            return
        }
        if(requestCode==ggufModelPickerCode){
            if(resultCode!=RESULT_OK||data?.data==null)return
            val uri=data.data!!
            io.execute {
                val temp=File(cacheDir,"lbn-gguf-import.tmp")
                try{
                    contentResolver.openInputStream(uri)?.use{i->FileOutputStream(temp).use{o->i.copyTo(o);o.fd.sync()}}
                        ?:throw IllegalStateException("Could not read selected GGUF model.")
                    val info=GgufModelFiles(this).install(temp)
                    runOnUiThread{
                        notice("GGUF header checked; model copied privately. Size: "+android.text.format.Formatter.formatFileSize(this,info.sizeBytes)+". Run llama.cpp smoke test to check actual compatibility.")
                        web.evaluateJavascript("window.renderGgufModelStatus && window.renderGgufModelStatus(true)",null)
                    }
                }catch(e:Exception){runOnUiThread{notice(e.message?:"GGUF import failed.")}}
                finally{temp.delete()}
            }
            return
        }
        if (requestCode == councilModelPickerCode) {
            if (resultCode != RESULT_OK || data?.data == null) return
            val uri = data.data!!
            io.execute {
                val staging = File(cacheDir, "lbn-council-model-import.tmp")
                try {
                    val displayName = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    } ?: "Council model"
                    contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(staging).use { output -> input.copyTo(output); output.fd.sync() }
                    } ?: throw IllegalStateException("Could not read the selected council model.")
                    CouncilModelRegistry(this).install(staging, displayName)
                    val count = CouncilModelRegistry(this).councilModels().size
                    runOnUiThread {
                        notice("Additional local council model installed and inference-tested. Council models available: $count.")
                        web.evaluateJavascript("window.refreshCouncilModels && window.refreshCouncilModels()", null)
                    }
                } catch (error: Exception) {
                    runOnUiThread { notice(error.message ?: "Council model installation failed.") }
                } finally { staging.delete() }
            }
            return
        }
        if (requestCode == modelPickerCode) {
            if (resultCode != RESULT_OK || data == null) return
            val uris = mutableListOf<Uri>()
            data.clipData?.let { clip -> for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri) }
                ?: data.data?.let { uris.add(it) }
            io.execute {
                val staging = File(cacheDir, "lbn-model-import").apply { deleteRecursively(); mkdirs() }
                val selected = linkedMapOf<String, File>()
                try {
                    for (uri in uris) {
                        val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                            if (it.moveToFirst()) it.getString(0) else null
                        } ?: continue
                        val expected = listOf(
                            WhisperModelFiles.ENCODER_NAME,
                            WhisperModelFiles.DECODER_NAME,
                            WhisperModelFiles.TOKENS_NAME
                        ).firstOrNull { name.equals(it, ignoreCase = true) } ?: continue
                        val destination = File(staging, expected)
                        contentResolver.openInputStream(uri)?.use { input ->
                            destination.outputStream().use { output -> input.copyTo(output) }
                        } ?: throw IllegalStateException("Could not read model file: " + name)
                        selected[expected] = destination
                    }
                    WhisperModelFiles(this).install(selected)
                    runOnUiThread { notice("Offline Whisper model installed. Transcription is ready to use."); refreshSessions() }
                } catch (error: Exception) {
                    runOnUiThread { notice(error.message ?: "Model installation failed.") }
                } finally {
                    staging.deleteRecursively()
                }
            }
            return
        }
        if (requestCode != pickerCode) return
        val sessionId = targetSession
        targetSession = null
        if (resultCode != RESULT_OK || data == null || sessionId == null) return
        val uris = mutableListOf<Uri>()
        data.clipData?.let { clip -> for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri) }
            ?: data.data?.let { uris.add(it) }
        importingSession = sessionId
        io.execute {
            var imported = 0
            val failures = mutableListOf<String>()
            val folder = File(filesDir, "lectures/" + sessionId).apply { mkdirs() }
            for ((index, uri) in uris.withIndex()) {
                var destination: File? = null
                try {
                    val mime = contentResolver.getType(uri)
                    if (mime != null && !mime.startsWith("audio/")) {
                        failures.add("File " + (index + 1) + ": not an audio file")
                        continue
                    }
                    val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    } ?: "audio_part_" + (index + 1)
                    val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(100).ifBlank { "audio_part" }
                    val outputFile = File(folder, UUID.randomUUID().toString() + "_" + safe)
                    destination = outputFile
                    val size = contentResolver.openInputStream(uri)?.use { input ->
                        outputFile.outputStream().use { output -> input.copyTo(output) }
                        outputFile.length()
                    } ?: 0L
                    require(size > 0L) { "Empty or unreadable file" }
                    val retriever = android.media.MediaMetadataRetriever()
                    val durationMs = try {
                        retriever.setDataSource(outputFile.absolutePath)
                        retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    } finally { retriever.release() }
                    require(durationMs > 0L) { "Audio duration could not be read; file may be unsupported or damaged" }
                    db.addPart(sessionId, name, outputFile.absolutePath, mime, size, durationMs)
                    imported++
                    destination = null
                } catch (e: Exception) {
                    destination?.delete()
                    failures.add("File " + (index + 1) + ": " + (e.message ?: "import failed"))
                }
            }
            importingSession = null
            runOnUiThread {
                val summary = imported.toString() + " of " + uris.size + " audio file(s) imported."
                notice(if (failures.isEmpty()) summary else summary + " " + failures.take(3).joinToString("; "))
                refreshSessions()
            }
        }
    }

    private fun safeExportName(value: String): String =
        value.replace(Regex("[^A-Za-z0-9._-]+"), "_").trim('_').take(70).ifBlank { "Lecture" }

    private fun launchExport(bytes: ByteArray, mime: String, fileName: String) {
        runOnUiThread {
            pendingExportBytes = bytes
            pendingExportMime = mime
            pendingExportName = fileName
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = mime
                putExtra(Intent.EXTRA_TITLE, fileName)
            }
            try { startActivityForResult(intent, exportPickerCode) }
            catch (error: Exception) {
                pendingExportBytes = null
                notice(error.message ?: "No document provider is available.")
            }
        }
    }

    private fun refreshSessions() {
        io.execute {
            val data = JSONArray()
            db.sessions().forEach { s -> data.put(JSONObject().apply {
                put("id", s.id); put("title", s.title); put("status", s.status)
                put("parts", s.parts); put("durationMs", s.durationMs)
                put("jobState", s.jobState ?: JSONObject.NULL); put("plannedChunks", s.plannedChunks)
            }) }
            runOnUiThread {
                web.evaluateJavascript("window.renderSessions && window.renderSessions(" + JSONObject.quote(data.toString()) + ")", null)
                web.evaluateJavascript("window.renderModelStatus && window.renderModelStatus(" + WhisperModelFiles(this@MainActivity).isReady() + ")", null)
                web.evaluateJavascript("window.renderNotesModelStatus && window.renderNotesModelStatus(" + NotesModelFiles(this@MainActivity).isReady() + ")", null)
                web.evaluateJavascript("window.renderGgufModelStatus && window.renderGgufModelStatus(" + GgufModelFiles(this@MainActivity).isReady() + ")", null)
                web.evaluateJavascript("window.refreshNotesRuntime && window.refreshNotesRuntime()", null)
            }
        }
    }

    private fun notice(message: String) {
        web.evaluateJavascript("window.showNotice && window.showNotice(" + JSONObject.quote(message) + ")", null)
    }

    override fun onDestroy() {
        io.shutdown()
        web.removeJavascriptInterface("LBN")
        web.destroy()
        db.close()
        super.onDestroy()
    }
}
