package com.lbnstudio.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class SessionRow(
    val id: Long,
    val title: String,
    val status: String,
    val parts: Int,
    val durationMs: Long,
    val jobState: String?,
    val plannedChunks: Int
)

class LectureDatabase(context: Context) : SQLiteOpenHelper(context, "lbn_studio.db", null, 11) {
    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE sessions (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, status TEXT NOT NULL DEFAULT 'OPEN', created_at INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE audio_parts (id INTEGER PRIMARY KEY AUTOINCREMENT, session_id INTEGER NOT NULL REFERENCES sessions(id) ON DELETE CASCADE, name TEXT NOT NULL, path TEXT NOT NULL, mime TEXT, bytes INTEGER NOT NULL, duration_ms INTEGER NOT NULL DEFAULT 0, position INTEGER NOT NULL, added_at INTEGER NOT NULL, UNIQUE(session_id,position))")
        db.execSQL("CREATE INDEX audio_session_order ON audio_parts(session_id,position)")
        createProcessingTables(db)
        createTranscriptTable(db)
        createNotesFoundationTables(db)
        createNoteGenerationTable(db)
        createNoteAuditTable(db)
        createNoteCorrectionTables(db)
        createNoteCouncilTable(db)
    }

    private fun createNotesFoundationTables(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE transcript_structure (id INTEGER PRIMARY KEY AUTOINCREMENT, session_id INTEGER NOT NULL REFERENCES sessions(id) ON DELETE CASCADE, ordinal INTEGER NOT NULL, kind TEXT NOT NULL, text TEXT NOT NULL, audio_part_position INTEGER NOT NULL, start_ms INTEGER NOT NULL, end_ms INTEGER NOT NULL, source_chunk_ids_json TEXT NOT NULL, flags_json TEXT NOT NULL, created_at INTEGER NOT NULL, UNIQUE(session_id,ordinal))")
        db.execSQL("CREATE INDEX structure_session_order ON transcript_structure(session_id,ordinal)")
        db.execSQL("CREATE TABLE notes_documents (id INTEGER PRIMARY KEY AUTOINCREMENT, session_id INTEGER NOT NULL UNIQUE REFERENCES sessions(id) ON DELETE CASCADE, state TEXT NOT NULL, source_revision INTEGER NOT NULL DEFAULT 0, content_markdown TEXT, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE note_sections (id INTEGER PRIMARY KEY AUTOINCREMENT, document_id INTEGER NOT NULL REFERENCES notes_documents(id) ON DELETE CASCADE, ordinal INTEGER NOT NULL, heading TEXT NOT NULL, content TEXT NOT NULL, source_structure_ids_json TEXT NOT NULL, UNIQUE(document_id,ordinal))")
        db.execSQL("CREATE TABLE coverage_records (id INTEGER PRIMARY KEY AUTOINCREMENT, document_id INTEGER NOT NULL REFERENCES notes_documents(id) ON DELETE CASCADE, structure_id INTEGER NOT NULL REFERENCES transcript_structure(id) ON DELETE CASCADE, status TEXT NOT NULL, note_section_id INTEGER REFERENCES note_sections(id) ON DELETE SET NULL, rationale TEXT, checked_at INTEGER NOT NULL, UNIQUE(document_id,structure_id))")
        db.execSQL("CREATE TABLE verification_records (id INTEGER PRIMARY KEY AUTOINCREMENT, document_id INTEGER NOT NULL REFERENCES notes_documents(id) ON DELETE CASCADE, scope TEXT NOT NULL, status TEXT NOT NULL, findings_json TEXT NOT NULL, verifier TEXT NOT NULL, created_at INTEGER NOT NULL)")
    }

    private fun createNoteGenerationTable(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE note_generation_batches (id INTEGER PRIMARY KEY AUTOINCREMENT, document_id INTEGER NOT NULL REFERENCES notes_documents(id) ON DELETE CASCADE, batch_index INTEGER NOT NULL, source_block_ids_json TEXT NOT NULL, state TEXT NOT NULL, output_json TEXT, error TEXT, updated_at INTEGER NOT NULL, UNIQUE(document_id,batch_index))")
        db.execSQL("CREATE INDEX note_batches_document_order ON note_generation_batches(document_id,batch_index)")
    }

    private fun createProcessingTables(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE processing_jobs (id INTEGER PRIMARY KEY AUTOINCREMENT, session_id INTEGER NOT NULL UNIQUE REFERENCES sessions(id) ON DELETE CASCADE, state TEXT NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, error TEXT)")
        db.execSQL("CREATE TABLE audio_chunks (id INTEGER PRIMARY KEY AUTOINCREMENT, job_id INTEGER NOT NULL REFERENCES processing_jobs(id) ON DELETE CASCADE, audio_part_id INTEGER NOT NULL REFERENCES audio_parts(id) ON DELETE CASCADE, sequence INTEGER NOT NULL, start_ms INTEGER NOT NULL, end_ms INTEGER NOT NULL, state TEXT NOT NULL DEFAULT 'PLANNED', transcript_path TEXT, output_path TEXT, UNIQUE(job_id,sequence))")
        db.execSQL("CREATE INDEX chunks_job_order ON audio_chunks(job_id,sequence)")
    }

    private fun createTranscriptTable(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE transcript_segments (id INTEGER PRIMARY KEY AUTOINCREMENT, chunk_id INTEGER NOT NULL UNIQUE REFERENCES audio_chunks(id) ON DELETE CASCADE, audio_part_id INTEGER NOT NULL REFERENCES audio_parts(id) ON DELETE CASCADE, sequence INTEGER NOT NULL, start_ms INTEGER NOT NULL, end_ms INTEGER NOT NULL, text TEXT NOT NULL, timing_json TEXT, created_at INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX transcript_part_order ON transcript_segments(audio_part_id,sequence)")
    }

    private fun createNoteAuditTable(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE note_audit_batches (id INTEGER PRIMARY KEY AUTOINCREMENT, document_id INTEGER NOT NULL REFERENCES notes_documents(id) ON DELETE CASCADE, batch_index INTEGER NOT NULL, source_block_ids_json TEXT NOT NULL, state TEXT NOT NULL, output_json TEXT, error TEXT, updated_at INTEGER NOT NULL, UNIQUE(document_id,batch_index))")
        db.execSQL("CREATE INDEX note_audit_document_order ON note_audit_batches(document_id,batch_index)")
    }

    private fun createNoteCorrectionTables(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE note_correction_proposals (id INTEGER PRIMARY KEY AUTOINCREMENT, document_id INTEGER NOT NULL REFERENCES notes_documents(id) ON DELETE CASCADE, section_ordinal INTEGER NOT NULL, source_block_ids_json TEXT NOT NULL, original_heading TEXT NOT NULL, original_content TEXT NOT NULL, proposed_heading TEXT NOT NULL, proposed_content TEXT NOT NULL, rationale TEXT NOT NULL, status TEXT NOT NULL DEFAULT 'PENDING', created_at INTEGER NOT NULL, reviewed_at INTEGER)")
        db.execSQL("CREATE INDEX note_correction_document_status ON note_correction_proposals(document_id,status,section_ordinal)")
        db.execSQL("CREATE TABLE note_section_revisions (id INTEGER PRIMARY KEY AUTOINCREMENT, document_id INTEGER NOT NULL REFERENCES notes_documents(id) ON DELETE CASCADE, section_ordinal INTEGER NOT NULL, source TEXT NOT NULL, old_heading TEXT NOT NULL, old_content TEXT NOT NULL, new_heading TEXT NOT NULL, new_content TEXT NOT NULL, created_at INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX note_section_revisions_order ON note_section_revisions(document_id,section_ordinal,created_at)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE audio_parts ADD COLUMN duration_ms INTEGER NOT NULL DEFAULT 0")
        if (oldVersion < 3) createProcessingTables(db)
        else if (oldVersion < 4) db.execSQL("ALTER TABLE audio_chunks ADD COLUMN output_path TEXT")
        if (oldVersion < 5) createTranscriptTable(db)
        else if (oldVersion < 6) db.execSQL("ALTER TABLE transcript_segments ADD COLUMN timing_json TEXT")
        if (oldVersion < 7) createNotesFoundationTables(db)
        if (oldVersion < 8) createNoteGenerationTable(db)
        if (oldVersion < 9) createNoteAuditTable(db)
        if (oldVersion < 10) createNoteCorrectionTables(db)
        if (oldVersion < 11) createNoteCouncilTable(db)
    }

    fun createSession(title: String): Long {
        val v = ContentValues().apply {
            put("title", title.trim().ifBlank { "Untitled lecture" })
            put("status", "OPEN")
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insertOrThrow("sessions", null, v)
    }

    fun addPart(id: Long, name: String, path: String, mime: String?, bytes: Long, durationMs: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val open = db.rawQuery("SELECT 1 FROM sessions WHERE id=? AND status='OPEN'", arrayOf(id.toString()))
            check(open.use { it.moveToFirst() }) { "This lecture session is no longer open." }
            val c = db.rawQuery("SELECT COALESCE(MAX(position),0)+1 FROM audio_parts WHERE session_id=?", arrayOf(id.toString()))
            val position = c.use { if (it.moveToFirst()) it.getInt(0) else 1 }
            val v = ContentValues().apply {
                put("session_id", id); put("name", name); put("path", path); put("mime", mime)
                put("bytes", bytes); put("duration_ms", durationMs); put("position", position)
                put("added_at", System.currentTimeMillis())
            }
            db.insertOrThrow("audio_parts", null, v)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun status(id: Long): String? =
        readableDatabase.rawQuery("SELECT status FROM sessions WHERE id=?", arrayOf(id.toString())).use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    fun finish(id: Long): Boolean {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val c = db.rawQuery("SELECT COUNT(*) FROM audio_parts WHERE session_id=?", arrayOf(id.toString()))
            if (c.use { it.moveToFirst() && it.getInt(0) == 0 }) return false
            val v = ContentValues().apply { put("status", "READY") }
            val changed = db.update("sessions", v, "id=? AND status='OPEN'", arrayOf(id.toString())) > 0
            if (changed) db.setTransactionSuccessful()
            return changed
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Creates a durable, ordered chunk plan for local audio preparation and transcription.
     */
    fun prepareTranscriptionPlan(sessionId: Long): Int {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val session = db.rawQuery("SELECT status FROM sessions WHERE id=?", arrayOf(sessionId.toString()))
            val sessionStatus = session.use { if (it.moveToFirst()) it.getString(0) else null }
            check(sessionStatus == "READY") { "Finish audio intake before preparing transcription." }

            val existing = db.rawQuery(
                "SELECT id FROM processing_jobs WHERE session_id=?", arrayOf(sessionId.toString())
            )
            val existingId = existing.use { if (it.moveToFirst()) it.getLong(0) else null }
            if (existingId != null) {
                val count = db.rawQuery("SELECT COUNT(*) FROM audio_chunks WHERE job_id=?", arrayOf(existingId.toString()))
                val existingCount = count.use { if (it.moveToFirst()) it.getInt(0) else 0 }
                db.setTransactionSuccessful()
                return existingCount
            }

            val now = System.currentTimeMillis()
            val jobValues = ContentValues().apply {
                put("session_id", sessionId); put("state", "PLANNING")
                put("created_at", now); put("updated_at", now)
            }
            val jobId = db.insertOrThrow("processing_jobs", null, jobValues)
            val parts = db.rawQuery(
                "SELECT id,duration_ms FROM audio_parts WHERE session_id=? ORDER BY position",
                arrayOf(sessionId.toString())
            )
            var sequence = 0
            parts.use { cursor ->
                while (cursor.moveToNext()) {
                    val partId = cursor.getLong(0)
                    val duration = cursor.getLong(1)
                    check(duration > 0L) { "An audio part has no valid duration; re-import that file." }
                    var start = 0L
                    while (start < duration) {
                        val end = minOf(start + CHUNK_WINDOW_MS, duration)
                        val values = ContentValues().apply {
                            put("job_id", jobId); put("audio_part_id", partId)
                            put("sequence", sequence++); put("start_ms", start); put("end_ms", end)
                            put("state", "PLANNED")
                        }
                        db.insertOrThrow("audio_chunks", null, values)
                        if (end >= duration) break
                        start = (end - CHUNK_OVERLAP_MS).coerceAtLeast(start + 1L)
                    }
                }
            }
            check(sequence > 0) { "No audio chunks could be planned." }
            val update = ContentValues().apply {
                put("state", "PLAN_READY"); put("updated_at", System.currentTimeMillis())
            }
            db.update("processing_jobs", update, "id=?", arrayOf(jobId.toString()))
            db.setTransactionSuccessful()
            return sequence
        } finally {
            db.endTransaction()
        }
    }


    data class ChunkTask(val id: Long, val audioPath: String, val startMs: Long, val endMs: Long, val sequence: Int)

    fun pendingChunks(sessionId: Long): List<ChunkTask> =
        readableDatabase.rawQuery(
            "SELECT ch.id,a.path,ch.start_ms,ch.end_ms,ch.sequence FROM audio_chunks ch " +
                "JOIN processing_jobs j ON j.id=ch.job_id JOIN audio_parts a ON a.id=ch.audio_part_id " +
                "WHERE j.session_id=? AND ch.state!='READY' ORDER BY ch.sequence",
            arrayOf(sessionId.toString())
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(ChunkTask(c.getLong(0),c.getString(1),c.getLong(2),c.getLong(3),c.getInt(4)))
            }
        }

    fun markChunkReady(chunkId: Long, outputPath: String) {
        val values = ContentValues().apply { put("state","READY"); put("output_path",outputPath) }
        check(writableDatabase.update("audio_chunks",values,"id=?",arrayOf(chunkId.toString())) == 1)
    }

    data class TranscriptionTask(val id: Long, val partId: Long, val sequence: Int, val startMs: Long, val endMs: Long, val audioPath: String)

    fun transcriptionTasks(sessionId: Long): List<TranscriptionTask> =
        readableDatabase.rawQuery(
            "SELECT ch.id,ch.audio_part_id,ch.sequence,ch.start_ms,ch.end_ms,ch.output_path FROM audio_chunks ch " +
                "JOIN processing_jobs j ON j.id=ch.job_id WHERE j.session_id=? AND ch.state='READY' ORDER BY ch.sequence",
            arrayOf(sessionId.toString())
        ).use { c ->
            buildList { while (c.moveToNext()) if (!c.isNull(5)) add(TranscriptionTask(c.getLong(0),c.getLong(1),c.getInt(2),c.getLong(3),c.getLong(4),c.getString(5))) }
        }

    fun saveTranscriptChunk(task: TranscriptionTask, text: String, timingJson: String?) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val values = ContentValues().apply {
                put("chunk_id",task.id); put("audio_part_id",task.partId); put("sequence",task.sequence)
                put("start_ms",task.startMs); put("end_ms",task.endMs); put("text",text); put("timing_json",timingJson); put("created_at",System.currentTimeMillis())
            }
            db.insertWithOnConflict("transcript_segments",null,values,SQLiteDatabase.CONFLICT_REPLACE)
            val chunk = ContentValues().apply { put("state","TRANSCRIBED") }
            db.update("audio_chunks",chunk,"id=?",arrayOf(task.id.toString()))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun transcriptText(sessionId: Long): String = readableDatabase.rawQuery(
        "SELECT a.position,t.start_ms,t.end_ms,t.text FROM transcript_segments t " +
            "JOIN audio_parts a ON a.id=t.audio_part_id WHERE a.session_id=? ORDER BY a.position,t.sequence",
        arrayOf(sessionId.toString())
    ).use { c ->
        buildString {
            var previousPart = -1
            var previousEndMs = -1L
            var previousRawText = ""
            while (c.moveToNext()) {
                val part = c.getInt(0)
                val startMs = c.getLong(1)
                val endMs = c.getLong(2)
                val rawText = c.getString(3)
                val samePart = part == previousPart
                val windowsOverlap = samePart && previousEndMs > startMs
                val displayText = TranscriptOverlapDeduplicator.removeRepeatedPrefix(
                    previousRawText, rawText, windowsOverlap
                ).text
                append("[Audio ").append(part).append(" | ")
                    .append(timestamp(startMs)).append(" - ").append(timestamp(endMs)).append("]")
                appendLine()
                if (displayText.isNotBlank()) appendLine(displayText)
                appendLine()
                previousPart = part
                previousEndMs = endMs
                previousRawText = rawText
            }
        }.trim()
    }


    /** Rebuilds derived transcript blocks without modifying the immutable chunk transcript. */
    fun rebuildTranscriptStructure(sessionId: Long): Int {
        val source = readableDatabase.rawQuery(
            "SELECT t.chunk_id,a.position,t.sequence,t.start_ms,t.end_ms,t.text " +
                "FROM transcript_segments t JOIN audio_parts a ON a.id=t.audio_part_id " +
                "WHERE a.session_id=? ORDER BY a.position,t.sequence",
            arrayOf(sessionId.toString())
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(TranscriptSourceChunk(
                    c.getLong(0), c.getInt(1), c.getInt(2), c.getLong(3), c.getLong(4), c.getString(5)
                ))
            }
        }
        val derived = source.mapIndexed { index, chunk ->
            val previous = source.getOrNull(index - 1)
            val samePart = previous != null && previous.audioPartPosition == chunk.audioPartPosition
            val overlaps = samePart && previous!!.endMs > chunk.startMs
            val cleanText = if (previous != null && samePart)
                TranscriptOverlapDeduplicator.removeRepeatedPrefix(previous.text, chunk.text, overlaps).text
            else chunk.text
            chunk.copy(text = cleanText)
        }
        val units = TranscriptStructurer.structure(derived)
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("transcript_structure", "session_id=?", arrayOf(sessionId.toString()))
            val now = System.currentTimeMillis()
            units.forEach { unit ->
                val values = ContentValues().apply {
                    put("session_id", sessionId); put("ordinal", unit.ordinal); put("kind", unit.kind)
                    put("text", unit.text); put("audio_part_position", unit.audioPartPosition)
                    put("start_ms", unit.startMs); put("end_ms", unit.endMs)
                    put("source_chunk_ids_json", org.json.JSONArray(unit.sourceChunkIds).toString())
                    put("flags_json", org.json.JSONArray(unit.flags).toString()); put("created_at", now)
                }
                db.insertOrThrow("transcript_structure", null, values)
            }
            val existingDocument = db.rawQuery(
                "SELECT id FROM notes_documents WHERE session_id=?", arrayOf(sessionId.toString())
            ).use { if (it.moveToFirst()) it.getLong(0) else null }
            if (existingDocument == null) {
                val document = ContentValues().apply {
                    put("session_id", sessionId); put("state", "STRUCTURED")
                    put("source_revision", 1); putNull("content_markdown")
                    put("updated_at", now); put("created_at", now)
                }
                db.insertOrThrow("notes_documents", null, document)
            } else {
                db.delete("note_generation_batches", "document_id=?", arrayOf(existingDocument.toString()))
                db.delete("note_audit_batches", "document_id=?", arrayOf(existingDocument.toString()))
                db.delete("note_sections", "document_id=?", arrayOf(existingDocument.toString()))
                db.delete("verification_records", "document_id=?", arrayOf(existingDocument.toString()))
                db.execSQL(
                    "UPDATE notes_documents SET state='STRUCTURED', source_revision=source_revision+1, " +
                        "content_markdown=NULL, updated_at=? WHERE id=?",
                    arrayOf(now, existingDocument)
                )
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        return units.size
    }

    fun transcriptStructure(sessionId: Long): List<TranscriptStructuralUnit> =
        readableDatabase.rawQuery(
            "SELECT ordinal,kind,text,audio_part_position,start_ms,end_ms,source_chunk_ids_json,flags_json " +
                "FROM transcript_structure WHERE session_id=? ORDER BY ordinal",
            arrayOf(sessionId.toString())
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val sourceIds = org.json.JSONArray(c.getString(6))
                    val flags = org.json.JSONArray(c.getString(7))
                    add(TranscriptStructuralUnit(
                        c.getInt(0), c.getString(1), c.getString(2), c.getInt(3),
                        c.getLong(4), c.getLong(5),
                        (0 until sourceIds.length()).map { sourceIds.getLong(it) },
                        (0 until flags.length()).map { flags.getString(it) }
                    ))
                }
            }
        }

    data class NoteAuditBatchRecord(val index: Int, val sourceBlockIds: List<Int>, val state: String, val outputJson: String?)

    data class NoteBatchRecord(
        val index: Int, val sourceBlockIds: List<Int>, val state: String, val outputJson: String?
    )

    fun prepareNoteGeneration(sessionId: Long, batches: List<NotePromptBatch>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val document = db.rawQuery(
                "SELECT id,state FROM notes_documents WHERE session_id=?", arrayOf(sessionId.toString())
            ).use { if (it.moveToFirst()) it.getLong(0) to it.getString(1) else null }
                ?: throw IllegalStateException("Transcript structure has not been created.")
            val documentId = document.first
            val documentState = document.second
            val existing = db.rawQuery(
                "SELECT batch_index,source_block_ids_json FROM note_generation_batches WHERE document_id=? ORDER BY batch_index",
                arrayOf(documentId.toString())
            ).use { c -> buildList { while (c.moveToNext()) add(c.getInt(0) to c.getString(1)) } }
            val expected = batches.map { it.index to org.json.JSONArray(it.sourceBlockIds).toString() }
            val samePlan = existing == expected
            val reset = !samePlan || documentState == "NOTES_READY"
            val now = System.currentTimeMillis()
            if (reset) {
                db.delete("note_generation_batches", "document_id=?", arrayOf(documentId.toString()))
                db.delete("note_audit_batches", "document_id=?", arrayOf(documentId.toString()))
                db.delete("note_sections", "document_id=?", arrayOf(documentId.toString()))
                db.delete("coverage_records", "document_id=?", arrayOf(documentId.toString()))
                db.delete("verification_records", "document_id=?", arrayOf(documentId.toString()))
                batches.forEach { batch ->
                    val values = ContentValues().apply {
                        put("document_id", documentId); put("batch_index", batch.index)
                        put("source_block_ids_json", org.json.JSONArray(batch.sourceBlockIds).toString())
                        put("state", "PENDING"); put("updated_at", now)
                    }
                    db.insertOrThrow("note_generation_batches", null, values)
                }
            } else {
                db.execSQL(
                    "UPDATE note_generation_batches SET state='PENDING', error=NULL, updated_at=? " +
                        "WHERE document_id=? AND state!='COMPLETE'",
                    arrayOf(now, documentId)
                )
            }
            db.execSQL(
                "UPDATE notes_documents SET state='GENERATING', content_markdown=NULL, updated_at=? WHERE id=?",
                arrayOf(now, documentId)
            )
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun noteGenerationBatches(sessionId: Long): List<NoteBatchRecord> =
        readableDatabase.rawQuery(
            "SELECT b.batch_index,b.source_block_ids_json,b.state,b.output_json FROM note_generation_batches b " +
                "JOIN notes_documents d ON d.id=b.document_id WHERE d.session_id=? ORDER BY b.batch_index",
            arrayOf(sessionId.toString())
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val ids = org.json.JSONArray(c.getString(1))
                    add(NoteBatchRecord(
                        c.getInt(0), (0 until ids.length()).map { ids.getInt(it) },
                        c.getString(2), if (c.isNull(3)) null else c.getString(3)
                    ))
                }
            }
        }

    fun markNoteBatchRunning(sessionId: Long, batchIndex: Int) {
        val values = ContentValues().apply {
            put("state", "RUNNING"); putNull("error"); put("updated_at", System.currentTimeMillis())
        }
        check(writableDatabase.update(
            "note_generation_batches", values,
            "batch_index=? AND document_id=(SELECT id FROM notes_documents WHERE session_id=?)",
            arrayOf(batchIndex.toString(), sessionId.toString())
        ) == 1)
    }

    fun completeNoteBatch(sessionId: Long, batchIndex: Int, outputJson: String) {
        val values = ContentValues().apply {
            put("state", "COMPLETE"); put("output_json", outputJson); putNull("error")
            put("updated_at", System.currentTimeMillis())
        }
        check(writableDatabase.update(
            "note_generation_batches", values,
            "batch_index=? AND document_id=(SELECT id FROM notes_documents WHERE session_id=?)",
            arrayOf(batchIndex.toString(), sessionId.toString())
        ) == 1)
    }

    fun failNoteBatch(sessionId: Long, batchIndex: Int, error: String?) {
        val values = ContentValues().apply {
            put("state", "FAILED"); put("error", error?.take(500)); put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.update(
            "note_generation_batches", values,
            "batch_index=? AND document_id=(SELECT id FROM notes_documents WHERE session_id=?)",
            arrayOf(batchIndex.toString(), sessionId.toString())
        )
    }

    fun failAllNoteBatches(sessionId: Long, error: String?) {
        val values = ContentValues().apply {
            put("state", "FAILED"); put("output_json", null as String?)
            put("error", error?.take(500)); put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.update(
            "note_generation_batches", values,
            "document_id=(SELECT id FROM notes_documents WHERE session_id=?)",
            arrayOf(sessionId.toString())
        )
    }

    fun updateNotesDocumentState(sessionId: Long, state: String) {
        val values = ContentValues().apply { put("state", state); put("updated_at", System.currentTimeMillis()) }
        writableDatabase.update("notes_documents", values, "session_id=?", arrayOf(sessionId.toString()))
    }

    fun saveGeneratedNotes(sessionId: Long, draft: CompleteNotesDraft) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val documentId = db.rawQuery(
                "SELECT id FROM notes_documents WHERE session_id=?", arrayOf(sessionId.toString())
            ).use { if (it.moveToFirst()) it.getLong(0) else null }
                ?: throw IllegalStateException("Notes document is missing.")
            val structureIds = db.rawQuery(
                "SELECT id,ordinal FROM transcript_structure WHERE session_id=? ORDER BY ordinal",
                arrayOf(sessionId.toString())
            ).use { c -> buildMap { while (c.moveToNext()) put(c.getInt(1) + 1, c.getLong(0)) } }
            val allBlockIds = structureIds.keys
            require(allBlockIds.isNotEmpty()) { "No source blocks are available." }
            db.delete("note_sections", "document_id=?", arrayOf(documentId.toString()))
            db.delete("coverage_records", "document_id=?", arrayOf(documentId.toString()))
            val now = System.currentTimeMillis()
            val sections = mutableListOf<GeneratedNoteSection>()
            sections += draft.sections
            if (draft.keyPoints.isNotEmpty()) sections += GeneratedNoteSection(
                "Key Points", draft.keyPoints.joinToString("\n") { "- $it" }, allBlockIds.toList()
            )
            if (draft.activeRecall.isNotEmpty()) sections += GeneratedNoteSection(
                "Active Recall",
                draft.activeRecall.mapIndexed { i, q -> "${i + 1}. Q: ${q.question}\n   A: ${q.answer}" }.joinToString("\n\n"),
                allBlockIds.toList()
            )
            if (draft.uncertainties.isNotEmpty()) sections += GeneratedNoteSection(
                "Claims or passages requiring review",
                draft.uncertainties.joinToString("\n") { "- $it" }, allBlockIds.toList()
            )
            val sectionForBlock = mutableMapOf<Int, Long>()
            sections.forEachIndexed { index, section ->
                val sourceDbIds = section.sourceBlockIds.distinct().map { id ->
                    structureIds[id] ?: throw IllegalArgumentException("Generated notes reference an unknown source block.")
                }
                val values = ContentValues().apply {
                    put("document_id", documentId); put("ordinal", index); put("heading", section.heading)
                    put("content", section.contentMarkdown)
                    put("source_structure_ids_json", org.json.JSONArray(sourceDbIds).toString())
                }
                val sectionId = db.insertOrThrow("note_sections", null, values)
                section.sourceBlockIds.forEach { blockId -> sectionForBlock.putIfAbsent(blockId, sectionId) }
            }
            require(sectionForBlock.keys.containsAll(allBlockIds)) {
                "At least one source block is not mapped to a note section."
            }
            allBlockIds.forEach { blockId ->
                val coverage = ContentValues().apply {
                    put("document_id", documentId); put("structure_id", structureIds.getValue(blockId))
                    put("status", "COVERED"); put("note_section_id", sectionForBlock.getValue(blockId))
                    put("rationale", "Referenced by a generated note section."); put("checked_at", now)
                }
                db.insertOrThrow("coverage_records", null, coverage)
            }
            val document = ContentValues().apply {
                put("state", "NOTES_READY"); put("content_markdown", draft.markdown); put("updated_at", now)
            }
            db.update("notes_documents", document, "id=?", arrayOf(documentId.toString()))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun notesMarkdown(sessionId: Long): String? =
        readableDatabase.rawQuery(
            "SELECT content_markdown FROM notes_documents WHERE session_id=? AND state='NOTES_READY'",
            arrayOf(sessionId.toString())
        ).use { if (it.moveToFirst() && !it.isNull(0)) it.getString(0) else null }


    fun noteCorrectionTasks(sessionId: Long): List<NoteCorrectionTask> {
        val documentId=readableDatabase.rawQuery("SELECT id FROM notes_documents WHERE session_id=? AND state='NOTES_READY'",arrayOf(sessionId.toString())).use{if(it.moveToFirst())it.getLong(0) else null}?:return emptyList()
        val findingsJson=readableDatabase.rawQuery("SELECT findings_json FROM verification_records WHERE document_id=? AND scope='SEMANTIC_OMISSION' ORDER BY created_at DESC LIMIT 1",arrayOf(documentId.toString())).use{if(it.moveToFirst())it.getString(0) else null}?:return emptyList()
        val findings=org.json.JSONArray(findingsJson)
        val findingByBlock=(0 until findings.length()).map{findings.getJSONObject(it)}.filter{
            it.getString("status")!="PRESERVED"||it.getJSONArray("missing_details").length()>0||it.getJSONArray("unsupported_claims").length()>0
        }.associateBy{it.getInt("block_id")}
        if(findingByBlock.isEmpty())return emptyList()
        val sources=noteAuditSources(sessionId).associateBy{it.blockId}
        val structureIds=readableDatabase.rawQuery("SELECT id,ordinal FROM transcript_structure WHERE session_id=?",arrayOf(sessionId.toString())).use{c->buildMap{while(c.moveToNext())put(c.getLong(0),c.getInt(1)+1)}}
        val sections=readableDatabase.rawQuery("SELECT ordinal,heading,content,source_structure_ids_json FROM note_sections WHERE document_id=? ORDER BY ordinal",arrayOf(documentId.toString())).use{c->
            buildList{while(c.moveToNext()){
                val ids=org.json.JSONArray(c.getString(3))
                val blocks=(0 until ids.length()).mapNotNull{structureIds[ids.getLong(it)]}
                add(Triple(c.getInt(0),c.getString(1),c.getString(2)) to blocks)
            }}
        }
        return sections.mapNotNull{(section,blockIds)->
            val linked=blockIds.distinct().filter{it in findingByBlock}
            if(linked.isEmpty())null else {
                val context=linked.mapNotNull sourceLoop@{id->
                    val source=sources[id]?:return@sourceLoop null
                    val finding=findingByBlock[id]?:return@sourceLoop null
                    val summary=buildString{
                        append("Status: ").append(finding.getString("status"))
                        val missing=finding.getJSONArray("missing_details");val unsupported=finding.getJSONArray("unsupported_claims")
                        for(i in 0 until missing.length())append("\nPotentially missing: ").append(missing.getString(i))
                        for(i in 0 until unsupported.length())append("\nPotentially unsupported: ").append(unsupported.getString(i))
                        append("\nAuditor rationale: ").append(finding.optString("rationale"))
                    }
                    NoteCorrectionSource(id,source.transcript,summary)
                }
                if(context.isEmpty())null else NoteCorrectionTask(section.first,section.second,section.third,context)
            }
        }
    }

    fun prepareNoteCorrectionProposals(sessionId:Long){
        val doc=writableDatabase.rawQuery("SELECT id FROM notes_documents WHERE session_id=? AND state='NOTES_READY'",arrayOf(sessionId.toString())).use{if(it.moveToFirst())it.getLong(0) else null}?:throw IllegalStateException("Completed notes are unavailable.")
        writableDatabase.delete("note_correction_proposals","document_id=? AND status='PENDING'",arrayOf(doc.toString()))
    }

    fun saveNoteCorrectionProposal(sessionId:Long,proposal:NoteCorrectionProposal){
        val doc=writableDatabase.rawQuery("SELECT id FROM notes_documents WHERE session_id=? AND state='NOTES_READY'",arrayOf(sessionId.toString())).use{if(it.moveToFirst())it.getLong(0) else null}?:throw IllegalStateException("Completed notes are unavailable.")
        val values=ContentValues().apply{
            put("document_id",doc);put("section_ordinal",proposal.sectionOrdinal);put("source_block_ids_json",org.json.JSONArray(proposal.sourceBlockIds).toString())
            put("original_heading",proposal.originalHeading);put("original_content",proposal.originalContent);put("proposed_heading",proposal.proposedHeading)
            put("proposed_content",proposal.proposedContent);put("rationale",proposal.rationale);put("status","PENDING");put("created_at",System.currentTimeMillis())
        }
        writableDatabase.insertOrThrow("note_correction_proposals",null,values)
    }

    fun noteCorrectionProposalsJson(sessionId:Long):String{
        val rows=org.json.JSONArray()
        readableDatabase.rawQuery("SELECT p.id,p.section_ordinal,p.source_block_ids_json,p.original_heading,p.original_content,p.proposed_heading,p.proposed_content,p.rationale,p.status FROM note_correction_proposals p JOIN notes_documents d ON d.id=p.document_id WHERE d.session_id=? ORDER BY p.created_at DESC,p.section_ordinal",arrayOf(sessionId.toString())).use{c->
            while(c.moveToNext())rows.put(org.json.JSONObject().put("id",c.getLong(0)).put("ordinal",c.getInt(1)).put("sourceBlockIds",org.json.JSONArray(c.getString(2)))
                .put("originalHeading",c.getString(3)).put("originalContent",c.getString(4)).put("proposedHeading",c.getString(5)).put("proposedContent",c.getString(6)).put("rationale",c.getString(7)).put("status",c.getString(8)))
        }
        return rows.toString()
    }

    fun reviewNoteCorrection(sessionId:Long,proposalId:Long,accept:Boolean):Boolean{
        val database=writableDatabase;database.beginTransaction()
        try{
            val row=database.rawQuery("SELECT p.document_id,p.section_ordinal,p.original_heading,p.original_content,p.proposed_heading,p.proposed_content,p.status FROM note_correction_proposals p JOIN notes_documents d ON d.id=p.document_id WHERE p.id=? AND d.session_id=?",arrayOf(proposalId.toString(),sessionId.toString())).use{c->
                if(c.moveToFirst())listOf(c.getLong(0).toString(),c.getInt(1).toString(),c.getString(2),c.getString(3),c.getString(4),c.getString(5),c.getString(6)) else null
            }?:return false
            if(row[6]!="PENDING")return false
            val doc=row[0];val ordinal=row[1]
            if(accept){
                val current=database.rawQuery("SELECT heading,content FROM note_sections WHERE document_id=? AND ordinal=?",arrayOf(doc,ordinal)).use{c->if(c.moveToFirst())c.getString(0) to c.getString(1) else null}?:return false
                if(current.first!=row[2]||current.second!=row[3]){
                    database.execSQL("UPDATE note_correction_proposals SET status='STALE',reviewed_at=? WHERE id=?",arrayOf(System.currentTimeMillis(),proposalId))
                    database.setTransactionSuccessful();return false
                }
                database.insertOrThrow("note_section_revisions",null,ContentValues().apply{
                    put("document_id",doc);put("section_ordinal",ordinal.toInt());put("source","AI_PROPOSAL")
                    put("old_heading",row[2]);put("old_content",row[3]);put("new_heading",row[4]);put("new_content",row[5]);put("created_at",System.currentTimeMillis())
                })
                check(database.update("note_sections",ContentValues().apply{put("heading",row[4]);put("content",row[5])},"document_id=? AND ordinal=?",arrayOf(doc,ordinal))==1)
                val markdown=database.rawQuery("SELECT heading,content FROM note_sections WHERE document_id=? ORDER BY ordinal",arrayOf(doc)).use{c->buildString{
                    appendLine("# Complete Lecture Notes");appendLine()
                    while(c.moveToNext()){appendLine("## "+c.getString(0));appendLine();appendLine(c.getString(1));appendLine()}
                }.trim()}
                database.update("notes_documents",ContentValues().apply{put("content_markdown",markdown);put("updated_at",System.currentTimeMillis())},"id=?",arrayOf(doc))
                database.delete("note_audit_batches","document_id=?",arrayOf(doc))
                database.delete("verification_records","document_id=? AND scope IN ('SEMANTIC_OMISSION','FINAL_REVIEW','MODEL_COUNCIL')",arrayOf(doc))
            }
            val reviewedAt=System.currentTimeMillis()
            database.update("note_correction_proposals",ContentValues().apply{put("status",if(accept)"ACCEPTED" else "REJECTED");put("reviewed_at",reviewedAt)},"id=?",arrayOf(proposalId.toString()))
            if(accept)database.update("note_correction_proposals",ContentValues().apply{put("status","STALE");put("reviewed_at",reviewedAt)},"document_id=? AND section_ordinal=? AND status='PENDING' AND id!=?",arrayOf(doc.toString(),ordinal.toString(),proposalId.toString()))
            database.setTransactionSuccessful();return true
        }finally{database.endTransaction()}
    }


    fun noteRevisionHistoryJson(sessionId: Long, ordinal: Int): String {
        val rows=org.json.JSONArray()
        readableDatabase.rawQuery("SELECT r.id,r.source,r.old_heading,r.old_content,r.new_heading,r.new_content,r.created_at FROM note_section_revisions r JOIN notes_documents d ON d.id=r.document_id WHERE d.session_id=? AND r.section_ordinal=? ORDER BY r.created_at,r.id",arrayOf(sessionId.toString(),ordinal.toString())).use { c ->
            while(c.moveToNext()) rows.put(org.json.JSONObject().put("id",c.getLong(0)).put("source",c.getString(1)).put("oldHeading",c.getString(2)).put("oldContent",c.getString(3)).put("newHeading",c.getString(4)).put("newContent",c.getString(5)).put("createdAt",c.getLong(6)))
        }
        return rows.toString()
    }
    fun noteSectionTraceabilityMarkdown(sessionId: Long, ordinal: Int): String {
        val section=readableDatabase.rawQuery("SELECT heading,source_structure_ids_json FROM note_sections ns JOIN notes_documents nd ON nd.id=ns.document_id WHERE nd.session_id=? AND ns.ordinal=? AND nd.state='NOTES_READY'",arrayOf(sessionId.toString(),ordinal.toString())).use { c -> if(c.moveToFirst()) c.getString(0) to org.json.JSONArray(c.getString(1)) else null } ?: return "No note section or source mapping is available."
        val ids=(0 until section.second.length()).map{section.second.getLong(it)}.toSet()
        val evidence=readableDatabase.rawQuery("SELECT id,ordinal,text,audio_part_position,start_ms,end_ms,source_chunk_ids_json FROM transcript_structure WHERE session_id=? ORDER BY ordinal",arrayOf(sessionId.toString())).use { c ->
            buildList { while(c.moveToNext()) if(c.getLong(0) in ids) {
                val chunks=org.json.JSONArray(c.getString(6))
                add(NoteSourcePassage(c.getInt(1)+1,c.getInt(3),c.getLong(4),c.getLong(5),(0 until chunks.length()).map{chunks.getLong(it)},c.getString(2)))
            }}
        }
        return NoteRevisionPipeline.sourceMarkdown(section.first,evidence)
    }
    private fun allNoteRevisions(sessionId: Long): List<NoteRevisionEvidence> =
        readableDatabase.rawQuery("SELECT r.id,r.source,r.old_heading,r.old_content,r.new_heading,r.new_content,r.created_at FROM note_section_revisions r JOIN notes_documents d ON d.id=r.document_id WHERE d.session_id=? ORDER BY r.created_at,r.id",arrayOf(sessionId.toString())).use { c ->
            buildList { while(c.moveToNext()) add(NoteRevisionEvidence(c.getLong(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getString(5),c.getLong(6))) }
        }
    fun restoreNoteRevision(sessionId: Long, revisionId: Long, targetSide: Int): Boolean {
        require(targetSide==0||targetSide==1){"Unknown revision target."}
        val db=writableDatabase;db.beginTransaction()
        try {
            val row=db.rawQuery("SELECT r.document_id,r.section_ordinal,r.old_heading,r.old_content,r.new_heading,r.new_content FROM note_section_revisions r JOIN notes_documents d ON d.id=r.document_id WHERE r.id=? AND d.session_id=? AND d.state='NOTES_READY'",arrayOf(revisionId.toString(),sessionId.toString())).use{c->if(c.moveToFirst())listOf(c.getLong(0),c.getInt(1),c.getString(2),c.getString(3),c.getString(4),c.getString(5)) else null}?:return false
            val doc=row[0] as Long;val ordinal=row[1] as Int
            val targetHeading=if(targetSide==0)row[2] as String else row[4] as String
            val targetContent=if(targetSide==0)row[3] as String else row[5] as String
            val current=db.rawQuery("SELECT heading,content FROM note_sections WHERE document_id=? AND ordinal=?",arrayOf(doc.toString(),ordinal.toString())).use{c->if(c.moveToFirst())c.getString(0) to c.getString(1) else null}?:return false
            if(current.first==targetHeading&&current.second==targetContent)return false
            val now=System.currentTimeMillis()
            db.insertOrThrow("note_section_revisions",null,ContentValues().apply{put("document_id",doc);put("section_ordinal",ordinal);put("source","REVISION_RESTORE");put("old_heading",current.first);put("old_content",current.second);put("new_heading",targetHeading);put("new_content",targetContent);put("created_at",now)})
            check(db.update("note_sections",ContentValues().apply{put("heading",targetHeading);put("content",targetContent)},"document_id=? AND ordinal=?",arrayOf(doc.toString(),ordinal.toString()))==1)
            val markdown=db.rawQuery("SELECT heading,content FROM note_sections WHERE document_id=? ORDER BY ordinal",arrayOf(doc.toString())).use{c->buildString{appendLine("# Complete Lecture Notes");appendLine();while(c.moveToNext()){appendLine("## "+c.getString(0));appendLine();appendLine(c.getString(1));appendLine()}}.trim()}
            db.update("notes_documents",ContentValues().apply{put("content_markdown",markdown);put("updated_at",now)},"id=?",arrayOf(doc.toString()))
            db.delete("note_audit_batches","document_id=?",arrayOf(doc.toString()))
            db.delete("verification_records","document_id=? AND scope IN ('SEMANTIC_OMISSION','FINAL_REVIEW','MODEL_COUNCIL')",arrayOf(doc.toString()))
            db.update("note_correction_proposals",ContentValues().apply{put("status","STALE");put("reviewed_at",now)},"document_id=? AND status='PENDING'",arrayOf(doc.toString()))
            db.setTransactionSuccessful();return true
        } finally { db.endTransaction() }
    }
    fun finalVerificationReportMarkdown(sessionId: Long, title: String): String? {
        val audit=readableDatabase.rawQuery("SELECT findings_json,created_at FROM verification_records vr JOIN notes_documents nd ON nd.id=vr.document_id WHERE nd.session_id=? AND vr.scope='SEMANTIC_OMISSION' ORDER BY vr.created_at DESC LIMIT 1",arrayOf(sessionId.toString())).use{c->if(c.moveToFirst())c.getString(0) to c.getLong(1) else null}?:return null
        val latestRevisionAt=readableDatabase.rawQuery("SELECT COALESCE(MAX(r.created_at),0) FROM note_section_revisions r JOIN notes_documents d ON d.id=r.document_id WHERE d.session_id=?",arrayOf(sessionId.toString())).use{if(it.moveToFirst())it.getLong(0) else 0L}
        if(audit.second<latestRevisionAt)return null
        val sectionRows=readableDatabase.rawQuery("SELECT ns.heading,ns.source_structure_ids_json FROM note_sections ns JOIN notes_documents nd ON nd.id=ns.document_id WHERE nd.session_id=? AND nd.state='NOTES_READY' ORDER BY ns.ordinal",arrayOf(sessionId.toString())).use{c->buildList{while(c.moveToNext()){val ids=org.json.JSONArray(c.getString(1));add(c.getString(0) to (0 until ids.length()).map{ids.getLong(it)}.toSet())}}}
        val structure=readableDatabase.rawQuery("SELECT id,ordinal,text,audio_part_position,start_ms,end_ms,source_chunk_ids_json FROM transcript_structure WHERE session_id=? ORDER BY ordinal",arrayOf(sessionId.toString())).use{c->buildList{while(c.moveToNext()){val chunks=org.json.JSONArray(c.getString(6));add(c.getLong(0) to NoteSourcePassage(c.getInt(1)+1,c.getInt(3),c.getLong(4),c.getLong(5),(0 until chunks.length()).map{chunks.getLong(it)},c.getString(2)))}}}
        val sections=sectionRows.map{(heading,ids)->heading to structure.filter{it.first in ids}.map{it.second}}
        val arr=org.json.JSONArray(audit.first)
        val findings=(0 until arr.length()).map{i->val x=arr.getJSONObject(i);fun strings(k:String):List<String>{val a=x.getJSONArray(k);return (0 until a.length()).map{a.getString(it)}};NoteAuditFinding(x.getInt("block_id"),x.getString("status"),strings("missing_details"),strings("unsupported_claims"),x.getString("rationale"))}
        val revisions=allNoteRevisions(sessionId)
        val report=NoteRevisionPipeline.finalReport(title,NoteAuditPipeline.report(findings),audit.second,latestRevisionAt,sections,revisions)
        val council=noteCouncilReportMarkdown(sessionId)
        val completeReport=if(council.isNullOrBlank())report else report+"\n\n---\n\n"+council
        val documentId=readableDatabase.rawQuery("SELECT id FROM notes_documents WHERE session_id=?",arrayOf(sessionId.toString())).use{if(it.moveToFirst())it.getLong(0) else null}?:return null
        val counts=org.json.JSONObject().put("sections",sectionRows.size).put("source_blocks",structure.size).put("revisions",revisions.size).put("audit_created_at",audit.second).put("latest_revision_at",latestRevisionAt)
        val writeDb=writableDatabase;writeDb.beginTransaction()
        try{writeDb.delete("verification_records","document_id=? AND scope='FINAL_REVIEW'",arrayOf(documentId.toString()));writeDb.insertOrThrow("verification_records",null,ContentValues().apply{put("document_id",documentId);put("scope","FINAL_REVIEW");put("status","CURRENT");put("findings_json",counts.toString());put("verifier","LBN local provenance and audit freshness check");put("created_at",System.currentTimeMillis())});writeDb.setTransactionSuccessful()}finally{writeDb.endTransaction()}
        return completeReport
    }


    data class NoteCouncilBatchRecord(val index:Int,val firstOutput:String?,val secondOutput:String?)

    private fun createNoteCouncilTable(db:SQLiteDatabase){
        db.execSQL("CREATE TABLE note_council_batches (id INTEGER PRIMARY KEY AUTOINCREMENT,document_id INTEGER NOT NULL REFERENCES notes_documents(id) ON DELETE CASCADE,batch_index INTEGER NOT NULL,state TEXT NOT NULL,first_output_json TEXT,second_output_json TEXT,error TEXT,updated_at INTEGER NOT NULL,UNIQUE(document_id,batch_index))")
        db.execSQL("CREATE INDEX note_council_document_order ON note_council_batches(document_id,batch_index)")
    }

    fun prepareNoteCouncil(sessionId:Long,batches:List<NoteAuditBatch>,forceFresh:Boolean=false){
        val db=writableDatabase;db.beginTransaction()
        try{
            val doc=db.rawQuery("SELECT id FROM notes_documents WHERE session_id=? AND state='NOTES_READY'",arrayOf(sessionId.toString())).use{if(it.moveToFirst())it.getLong(0) else null}?:error("Generate notes before running the model council.")
            val existing=db.rawQuery("SELECT batch_index FROM note_council_batches WHERE document_id=? ORDER BY batch_index",arrayOf(doc.toString())).use{c->buildList{while(c.moveToNext())add(c.getInt(0))}}
            if(existing!=batches.map{it.index}||forceFresh){
                db.delete("note_council_batches","document_id=?",arrayOf(doc.toString()))
                batches.forEach{batch->db.insertOrThrow("note_council_batches",null,ContentValues().apply{put("document_id",doc);put("batch_index",batch.index);put("state","PENDING");put("updated_at",System.currentTimeMillis())})}
            }
            db.setTransactionSuccessful()
        }finally{db.endTransaction()}
    }

    fun noteCouncilBatches(sessionId:Long):List<NoteCouncilBatchRecord> =
        readableDatabase.rawQuery("SELECT c.batch_index,c.first_output_json,c.second_output_json FROM note_council_batches c JOIN notes_documents d ON d.id=c.document_id WHERE d.session_id=? ORDER BY c.batch_index",arrayOf(sessionId.toString())).use{c->
            buildList{while(c.moveToNext())add(NoteCouncilBatchRecord(c.getInt(0),if(c.isNull(1))null else c.getString(1),if(c.isNull(2))null else c.getString(2)))}
        }

    fun markNoteCouncilBatchRunning(sessionId:Long,index:Int){
        val values=ContentValues().apply{put("state","RUNNING");putNull("error");put("updated_at",System.currentTimeMillis())}
        check(writableDatabase.update("note_council_batches",values,"batch_index=? AND document_id=(SELECT id FROM notes_documents WHERE session_id=?)",arrayOf(index.toString(),sessionId.toString()))==1)
    }

    fun completeNoteCouncilReview(sessionId:Long,index:Int,reviewer:String,output:String){
        require(reviewer==NoteCouncilPipeline.REVIEWER_FIDELITY||reviewer==NoteCouncilPipeline.REVIEWER_CRITICAL)
        val values=ContentValues().apply{
            put(if(reviewer==NoteCouncilPipeline.REVIEWER_FIDELITY)"first_output_json" else "second_output_json",output)
            put("updated_at",System.currentTimeMillis());putNull("error")
        }
        val db=writableDatabase
        check(db.update("note_council_batches",values,"batch_index=? AND document_id=(SELECT id FROM notes_documents WHERE session_id=?)",arrayOf(index.toString(),sessionId.toString()))==1)
        db.execSQL("UPDATE note_council_batches SET state=CASE WHEN first_output_json IS NOT NULL AND second_output_json IS NOT NULL THEN 'COMPLETE' ELSE 'RUNNING' END WHERE batch_index=? AND document_id=(SELECT id FROM notes_documents WHERE session_id=?)",arrayOf(index,sessionId))
    }

    fun failNoteCouncilBatch(sessionId:Long,index:Int,error:String?){
        writableDatabase.update("note_council_batches",ContentValues().apply{put("state","FAILED");put("error",error?.take(500));put("updated_at",System.currentTimeMillis())},"batch_index=? AND document_id=(SELECT id FROM notes_documents WHERE session_id=?)",arrayOf(index.toString(),sessionId.toString()))
    }

    fun saveNoteCouncilReport(sessionId:Long,markdown:String){
        val doc=readableDatabase.rawQuery("SELECT id FROM notes_documents WHERE session_id=? AND state='NOTES_READY'",arrayOf(sessionId.toString())).use{if(it.moveToFirst())it.getLong(0) else null}?:error("Notes document is not ready.")
        val db=writableDatabase;db.beginTransaction()
        try{
            db.delete("verification_records","document_id=? AND scope='MODEL_COUNCIL'",arrayOf(doc.toString()))
            db.insertOrThrow("verification_records",null,ContentValues().apply{put("document_id",doc);put("scope","MODEL_COUNCIL");put("status","REVIEWED");put("findings_json",org.json.JSONObject().put("markdown",markdown).toString());put("verifier","Two isolated local LiteRT-LM review passes");put("created_at",System.currentTimeMillis())})
            db.setTransactionSuccessful()
        }finally{db.endTransaction()}
    }

    fun noteCouncilReportMarkdown(sessionId:Long):String?{
        val json=readableDatabase.rawQuery("SELECT findings_json FROM verification_records v JOIN notes_documents d ON d.id=v.document_id WHERE d.session_id=? AND v.scope='MODEL_COUNCIL' ORDER BY v.created_at DESC LIMIT 1",arrayOf(sessionId.toString())).use{if(it.moveToFirst())it.getString(0) else null}?:return null
        return org.json.JSONObject(json).optString("markdown").takeIf{it.isNotBlank()}
    }

    fun noteSectionsJson(sessionId: Long): String? =
        readableDatabase.rawQuery(
            "SELECT ns.ordinal,ns.heading,ns.content FROM note_sections ns JOIN notes_documents nd ON nd.id=ns.document_id WHERE nd.session_id=? AND nd.state='NOTES_READY' ORDER BY ns.ordinal",
            arrayOf(sessionId.toString())
        ).use { c ->
            if (!c.moveToFirst()) return@use null
            val rows = org.json.JSONArray()
            do { rows.put(org.json.JSONObject().put("ordinal", c.getInt(0)).put("heading", c.getString(1)).put("content", c.getString(2))) } while (c.moveToNext())
            rows.toString()
        }

    fun updateNoteSection(sessionId: Long, ordinal: Int, heading: String, content: String): Boolean {
        val cleanHeading = heading.trim().take(180)
        require(cleanHeading.isNotBlank()) { "A section heading is required." }
        require(content.length <= 200_000) { "Section text is too large to save in one edit." }
        val database = writableDatabase
        database.beginTransaction()
        try {
            val documentId = database.rawQuery(
                "SELECT id FROM notes_documents WHERE session_id=? AND state='NOTES_READY'",
                arrayOf(sessionId.toString())
            ).use { if (it.moveToFirst()) it.getLong(0) else null } ?: return false
            val current=database.rawQuery("SELECT heading,content FROM note_sections WHERE document_id=? AND ordinal=?",arrayOf(documentId.toString(),ordinal.toString())).use{c->if(c.moveToFirst())c.getString(0) to c.getString(1) else null}?:return false
            if(current.first!=cleanHeading||current.second!=content)database.insertOrThrow("note_section_revisions",null,ContentValues().apply{
                put("document_id",documentId);put("section_ordinal",ordinal);put("source","MANUAL_EDIT")
                put("old_heading",current.first);put("old_content",current.second);put("new_heading",cleanHeading);put("new_content",content);put("created_at",System.currentTimeMillis())
            })
            if(current.first!=cleanHeading||current.second!=content)database.update("note_correction_proposals",ContentValues().apply{put("status","STALE");put("reviewed_at",System.currentTimeMillis())},"document_id=? AND section_ordinal=? AND status='PENDING'",arrayOf(documentId.toString(),ordinal.toString()))
            val values = ContentValues().apply { put("heading", cleanHeading); put("content", content) }
            if (database.update("note_sections", values, "document_id=? AND ordinal=?",
                    arrayOf(documentId.toString(), ordinal.toString())) != 1) return false
            val markdown = database.rawQuery(
                "SELECT heading,content FROM note_sections WHERE document_id=? ORDER BY ordinal",
                arrayOf(documentId.toString())
            ).use { c ->
                buildString {
                    appendLine("# Complete Lecture Notes")
                    appendLine()
                    while (c.moveToNext()) {
                        appendLine("## " + c.getString(0)); appendLine()
                        appendLine(c.getString(1)); appendLine()
                    }
                }.trim()
            }
            val document = ContentValues().apply { put("content_markdown", markdown); put("updated_at", System.currentTimeMillis()) }
            database.update("notes_documents", document, "id=?", arrayOf(documentId.toString()))
            database.delete("note_audit_batches", "document_id=?", arrayOf(documentId.toString()))
            database.delete("verification_records", "document_id=? AND scope IN ('SEMANTIC_OMISSION','FINAL_REVIEW','MODEL_COUNCIL')", arrayOf(documentId.toString()))
            database.setTransactionSuccessful()
            return true
        } finally { database.endTransaction() }
    }

    /** Deterministic mapping audit. It checks database links, not semantic completeness. */
    fun coverageAuditMarkdown(sessionId: Long): String {
        val rows = readableDatabase.rawQuery(
            "SELECT ts.ordinal,ts.text,cr.status,ns.heading " +
                "FROM transcript_structure ts " +
                "LEFT JOIN notes_documents nd ON nd.session_id=ts.session_id AND nd.state='NOTES_READY' " +
                "LEFT JOIN coverage_records cr ON cr.document_id=nd.id AND cr.structure_id=ts.id " +
                "LEFT JOIN note_sections ns ON ns.id=cr.note_section_id " +
                "WHERE ts.session_id=? ORDER BY ts.ordinal",
            arrayOf(sessionId.toString())
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(Triple(c.getInt(0) + 1, c.getString(2), c.getString(3)))
            }
        }
        val covered = rows.count { it.second == "COVERED" && !it.third.isNullOrBlank() }
        val missing = rows.filterNot { it.second == "COVERED" && !it.third.isNullOrBlank() }
        val status = if (rows.isNotEmpty() && missing.isEmpty()) "PASS" else "REVIEW"
        val findings = org.json.JSONArray().apply {
            missing.forEach { put(org.json.JSONObject().put("block", it.first).put("finding", "No valid note-section mapping")) }
        }
        val documentId = readableDatabase.rawQuery(
            "SELECT id FROM notes_documents WHERE session_id=?", arrayOf(sessionId.toString())
        ).use { if (it.moveToFirst()) it.getLong(0) else null }
        if (documentId != null) {
            val values = ContentValues().apply {
                put("document_id", documentId); put("scope", "STRUCTURAL_COVERAGE")
                put("status", status); put("findings_json", findings.toString())
                put("verifier", "LBN deterministic coverage audit")
                put("created_at", System.currentTimeMillis())
            }
            writableDatabase.insertOrThrow("verification_records", null, values)
        }
        return buildString {
            appendLine("# Source Coverage Audit")
            appendLine()
            appendLine("- Result: **$status**")
            appendLine("- Transcript blocks: **${rows.size}**")
            appendLine("- Blocks with a valid note-section link: **$covered**")
            appendLine("- Blocks without a valid link: **${missing.size}**")
            appendLine()
            appendLine("> Scope limitation: this deterministic audit checks structural database links only. It does not compare meaning, detect paraphrase omissions, or independently verify factual accuracy.")
            appendLine()
            appendLine("## Block-by-block results")
            rows.forEach { row ->
                appendLine("- Block ${row.first}: ${if (row.second == "COVERED" && !row.third.isNullOrBlank()) "Mapped to ${row.third}" else "REVIEW — no valid mapping"}")
            }
            if (rows.isEmpty()) appendLine("No transcript structure blocks were found.")
        }
    }


    /** Loads every source block with the text of note sections linked to that block. */
    fun noteAuditSources(sessionId: Long): List<NoteAuditSourceBlock> {
        val database = readableDatabase
        val structureIds = database.rawQuery(
            "SELECT id,ordinal FROM transcript_structure WHERE session_id=? ORDER BY ordinal",
            arrayOf(sessionId.toString())
        ).use { c -> buildMap { while (c.moveToNext()) put(c.getInt(1) + 1, c.getLong(0)) } }
        val sectionRows = database.rawQuery(
            "SELECT ns.heading,ns.content,ns.source_structure_ids_json FROM note_sections ns " +
                "JOIN notes_documents nd ON nd.id=ns.document_id WHERE nd.session_id=? AND nd.state='NOTES_READY' ORDER BY ns.ordinal",
            arrayOf(sessionId.toString())
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val ids = org.json.JSONArray(c.getString(2))
                    add(Triple(c.getString(0), c.getString(1), (0 until ids.length()).map { ids.getLong(it) }.toSet()))
                }
            }
        }
        val units = transcriptStructure(sessionId)
        return units.map { unit ->
            val structureId = structureIds[unit.ordinal + 1]
            val mapped = sectionRows.filter {
                structureId != null && structureId in it.third &&
                    it.first !in setOf("Key Points", "Active Recall", "Claims or passages requiring review")
            }.map { section ->
                val linkedSources = units.filter { linked ->
                    val linkedDbId = structureIds[linked.ordinal + 1]
                    linkedDbId != null && linkedDbId in section.third
                }.map { linked -> (linked.ordinal + 1) to linked.text }
                NoteAuditMappedSection(section.first, section.second, linkedSources)
            }
            NoteAuditSourceBlock(unit.ordinal + 1, unit.audioPartPosition, unit.startMs, unit.endMs, unit.text, mapped)
        }
    }

    fun prepareNoteAudit(sessionId: Long, batches: List<NoteAuditBatch>, forceFresh: Boolean = false) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val documentId = db.rawQuery(
                "SELECT id FROM notes_documents WHERE session_id=? AND state='NOTES_READY'",
                arrayOf(sessionId.toString())
            ).use { if (it.moveToFirst()) it.getLong(0) else null }
                ?: throw IllegalStateException("Generate complete notes before auditing.")
            val existing = db.rawQuery(
                "SELECT batch_index,source_block_ids_json FROM note_audit_batches WHERE document_id=? ORDER BY batch_index",
                arrayOf(documentId.toString())
            ).use { c -> buildList { while (c.moveToNext()) add(c.getInt(0) to c.getString(1)) } }
            val expected = batches.map { it.index to org.json.JSONArray(it.sourceBlockIds).toString() }
            if (existing != expected || forceFresh) {
                db.delete("note_audit_batches", "document_id=?", arrayOf(documentId.toString()))
                batches.forEach { batch ->
                    val values = ContentValues().apply {
                        put("document_id", documentId); put("batch_index", batch.index)
                        put("source_block_ids_json", org.json.JSONArray(batch.sourceBlockIds).toString())
                        put("state", "PENDING"); put("updated_at", System.currentTimeMillis())
                    }
                    db.insertOrThrow("note_audit_batches", null, values)
                }
            } else {
                db.execSQL("UPDATE note_audit_batches SET state='PENDING',error=NULL,updated_at=? WHERE document_id=? AND state!='COMPLETE'",
                    arrayOf(System.currentTimeMillis(), documentId))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun noteAuditBatches(sessionId: Long): List<NoteAuditBatchRecord> =
        readableDatabase.rawQuery(
            "SELECT b.batch_index,b.source_block_ids_json,b.state,b.output_json FROM note_audit_batches b " +
                "JOIN notes_documents d ON d.id=b.document_id WHERE d.session_id=? ORDER BY b.batch_index",
            arrayOf(sessionId.toString())
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val ids = org.json.JSONArray(c.getString(1))
                    add(NoteAuditBatchRecord(c.getInt(0), (0 until ids.length()).map { ids.getInt(it) },
                        c.getString(2), if (c.isNull(3)) null else c.getString(3)))
                }
            }
        }

    fun markNoteAuditBatchRunning(sessionId: Long, index: Int) {
        val values = ContentValues().apply {
            put("state", "RUNNING"); putNull("error"); put("updated_at", System.currentTimeMillis())
        }
        check(writableDatabase.update("note_audit_batches", values,
            "batch_index=? AND document_id=(SELECT id FROM notes_documents WHERE session_id=?)",
            arrayOf(index.toString(), sessionId.toString())) == 1)
    }

    fun completeNoteAuditBatch(sessionId: Long, index: Int, output: String) {
        val values = ContentValues().apply {
            put("state", "COMPLETE"); put("output_json", output); putNull("error")
            put("updated_at", System.currentTimeMillis())
        }
        check(writableDatabase.update("note_audit_batches", values,
            "batch_index=? AND document_id=(SELECT id FROM notes_documents WHERE session_id=?)",
            arrayOf(index.toString(), sessionId.toString())) == 1)
    }

    fun failNoteAuditBatch(sessionId: Long, index: Int, error: String?) {
        val values = ContentValues().apply {
            put("state", "FAILED"); put("error", error?.take(500)); put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.update("note_audit_batches", values,
            "batch_index=? AND document_id=(SELECT id FROM notes_documents WHERE session_id=?)",
            arrayOf(index.toString(), sessionId.toString()))
    }

    fun saveSemanticAudit(sessionId: Long, findings: List<NoteAuditFinding>) {
        val documentId = readableDatabase.rawQuery(
            "SELECT id FROM notes_documents WHERE session_id=? AND state='NOTES_READY'",
            arrayOf(sessionId.toString())
        ).use { if (it.moveToFirst()) it.getLong(0) else null }
            ?: throw IllegalStateException("Completed notes document is missing.")
        val json = org.json.JSONArray().apply {
            findings.forEach { finding ->
                put(org.json.JSONObject().apply {
                    put("block_id", finding.blockId); put("status", finding.status)
                    put("missing_details", org.json.JSONArray(finding.missingDetails))
                    put("unsupported_claims", org.json.JSONArray(finding.unsupportedClaims))
                    put("rationale", finding.rationale)
                })
            }
        }
        val clean = findings.all { it.status == "PRESERVED" && it.missingDetails.isEmpty() && it.unsupportedClaims.isEmpty() }
        val values = ContentValues().apply {
            put("document_id", documentId); put("scope", "SEMANTIC_OMISSION")
            put("status", if (clean) "NO_ISSUES_FLAGGED" else "REVIEW_REQUIRED")
            put("findings_json", json.toString()); put("verifier", "Local LiteRT-LM semantic comparison")
            put("created_at", System.currentTimeMillis())
        }
        val writeDb = writableDatabase
        writeDb.beginTransaction()
        try {
            writeDb.delete("verification_records", "document_id=? AND scope='SEMANTIC_OMISSION'",
                arrayOf(documentId.toString()))
            writeDb.insertOrThrow("verification_records", null, values)
            writeDb.setTransactionSuccessful()
        } finally { writeDb.endTransaction() }
    }

    fun semanticAuditMarkdown(sessionId: Long): String? {
        val jsonText = readableDatabase.rawQuery(
            "SELECT findings_json FROM verification_records vr JOIN notes_documents nd ON nd.id=vr.document_id " +
                "WHERE nd.session_id=? AND vr.scope='SEMANTIC_OMISSION' ORDER BY vr.created_at DESC LIMIT 1",
            arrayOf(sessionId.toString())
        ).use { if (it.moveToFirst()) it.getString(0) else null } ?: return null
        val array = org.json.JSONArray(jsonText)
        val findings = (0 until array.length()).map { i ->
            val item = array.getJSONObject(i)
            fun readList(key: String): List<String> {
                val values = item.getJSONArray(key)
                return (0 until values.length()).map { values.getString(it) }
            }
            NoteAuditFinding(item.getInt("block_id"), item.getString("status"),
                readList("missing_details"), readList("unsupported_claims"), item.getString("rationale"))
        }
        return NoteAuditPipeline.report(findings)
    }

    fun transcribedChunkCount(sessionId: Long): Int =
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM audio_chunks ch JOIN processing_jobs j ON j.id=ch.job_id WHERE j.session_id=? AND ch.state='TRANSCRIBED'",
            arrayOf(sessionId.toString())
        ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun transcriptTimingJson(sessionId: Long): String =
        readableDatabase.rawQuery(
            "SELECT a.position,t.sequence,t.start_ms,t.end_ms,t.timing_json FROM transcript_segments t " +
                "JOIN audio_parts a ON a.id=t.audio_part_id WHERE a.session_id=? ORDER BY a.position,t.sequence",
            arrayOf(sessionId.toString())
        ).use { c ->
            val rows = org.json.JSONArray()
            while (c.moveToNext()) {
                val row = org.json.JSONObject().put("audio_part",c.getInt(0))
                    .put("chunk_sequence",c.getInt(1)).put("chunk_start_ms",c.getLong(2)).put("chunk_end_ms",c.getLong(3))
                row.put("token_timing", if (c.isNull(4)) org.json.JSONObject.NULL else org.json.JSONObject(c.getString(4)))
                rows.put(row)
            }
            org.json.JSONObject().put("schema_version",1).put("chunks",rows).toString(2)
        }

    private fun timestamp(ms: Long): String {
        val seconds = ms / 1000L
        return String.format(java.util.Locale.ROOT,"%02d:%02d:%02d",seconds/3600,(seconds%3600)/60,seconds%60)
    }

    fun jobState(sessionId: Long): String? = readableDatabase.rawQuery("SELECT state FROM processing_jobs WHERE session_id=?", arrayOf(sessionId.toString())).use { if (it.moveToFirst()) it.getString(0) else null }

    fun updateJobState(sessionId: Long, state: String, error: String? = null) {
        val values = ContentValues().apply {
            put("state",state); put("updated_at",System.currentTimeMillis())
            if (error == null) putNull("error") else put("error",error.take(500))
        }
        writableDatabase.update("processing_jobs",values,"session_id=?",arrayOf(sessionId.toString()))
    }

    fun sessions(): List<SessionRow> =
        readableDatabase.rawQuery(
            "SELECT s.id,s.title,s.status,COUNT(a.id),COALESCE(SUM(a.duration_ms),0)," +
                "(SELECT j.state FROM processing_jobs j WHERE j.session_id=s.id)," +
                "(SELECT COUNT(*) FROM audio_chunks ch JOIN processing_jobs j2 ON j2.id=ch.job_id WHERE j2.session_id=s.id) " +
                "FROM sessions s LEFT JOIN audio_parts a ON a.session_id=s.id " +
                "GROUP BY s.id ORDER BY s.created_at DESC", null
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(
                    SessionRow(
                        c.getLong(0), c.getString(1), c.getString(2), c.getInt(3),
                        c.getLong(4), if (c.isNull(5)) null else c.getString(5), c.getInt(6)
                    )
                )
            }
        }

    companion object {
        const val CHUNK_WINDOW_MS = 10 * 60 * 1000L
        const val CHUNK_OVERLAP_MS = 15 * 1000L
    }
}
