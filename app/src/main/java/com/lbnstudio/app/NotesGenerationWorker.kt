package com.lbnstudio.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException

/** Sequential, resumable local note generation with per-batch durable checkpoints. */
class NotesGenerationWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val sessionId = inputData.getLong(KEY_SESSION_ID, -1L)
        if (sessionId <= 0L) return Result.failure()
        val database = LectureDatabase(applicationContext)
        var activeBatch = -1
        var generationStarted = false
        return try {
            val assignment = NotesRuntimeSelection(applicationContext).assignmentForSession(sessionId)
            val units = database.transcriptStructure(sessionId)
            check(units.isNotEmpty()) { "Build transcript structure before generating notes." }
            val batches = NoteGenerationPipeline.createBatches(units)
            check(batches.isNotEmpty()) { "No source blocks are available for note generation." }
            database.prepareNoteGeneration(sessionId, batches)
            database.updateJobState(sessionId, "NOTES_GENERATING")
            setForeground(foregroundInfo("Preparing ${assignment.kind.id} notes engine"))

            val records = database.noteGenerationBatches(sessionId).associateBy { it.index }
            val pending = batches.filter { records[it.index]?.state != "COMPLETE" }
            val prompts = pending.map { it.index to NoteGenerationPipeline.prompt(it) }
            NotesRuntimeRouter.generateBatches(
                applicationContext, assignment, prompts,
                onStarted = { index ->
                    activeBatch = index
                    generationStarted = true
                    database.markNoteBatchRunning(sessionId, index)
                    setForeground(foregroundInfo("Generating ${assignment.kind.id} notes · batch ${index + 1} of ${batches.size}"))
                    if (isStopped) throw CancellationException("Notes generation was stopped.")
                },
                onCompleted = { index, raw ->
                    NoteGenerationPipeline.parseAndValidate(raw, batches[index].sourceBlockIds.toSet())
                    database.completeNoteBatch(sessionId, index, raw)
                    activeBatch = -1
                },
                stage = NotesRuntimeStage.NOTES_GENERATION,
                sessionId = sessionId
            )

            val completed = database.noteGenerationBatches(sessionId).associateBy { it.index }
            val outputs = batches.map { batch ->
                val raw = completed[batch.index]?.outputJson
                    ?: throw IllegalStateException("A notes batch checkpoint is missing.")
                NoteGenerationPipeline.parseAndValidate(raw, batch.sourceBlockIds.toSet())
            }
            val draft = NoteGenerationPipeline.assemble(outputs, units.map { it.ordinal + 1 }.toSet())
            database.saveGeneratedNotes(sessionId, draft)
            database.updateJobState(sessionId, "NOTES_READY")
            Result.success(androidx.work.Data.Builder()
                .putInt("section_count", draft.sections.size)
                .putInt("key_point_count", draft.keyPoints.size)
                .putInt("recall_count", draft.activeRecall.size).build())
        } catch (cancelled: CancellationException) {
            database.updateNotesDocumentState(sessionId, "NOTES_PAUSED")
            database.updateJobState(sessionId, "NOTES_PAUSED", cancelled.message)
            Result.retry()
        } catch (error: Exception) {
            if (activeBatch >= 0) database.failNoteBatch(sessionId, activeBatch, error.message)
            else if (generationStarted) database.failAllNoteBatches(sessionId, error.message)
            database.updateNotesDocumentState(sessionId, "NOTES_FAILED")
            database.updateJobState(sessionId, "NOTES_FAILED", error.message)
            Result.failure(androidx.work.Data.Builder().putString("error", error.message).build())
        } finally {
            database.close()
        }
    }

    private suspend fun foregroundInfo(message: String): ForegroundInfo {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "LBN notes generation", NotificationManager.IMPORTANCE_LOW))
        }
        val notification: Notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("LBN Studio").setContentText(message)
            .setOngoing(true).setOnlyAlertOnce(true).build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(NOTIFICATION_ID, notification)
    }

    companion object {
        const val KEY_SESSION_ID = "session_id"
        private const val CHANNEL_ID = "lbn_notes_generation"
        private const val NOTIFICATION_ID = 7302
    }
}
