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

/** Resumable, on-device semantic comparison of transcript blocks against generated notes. */
class NotesAuditWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val sessionId = inputData.getLong(KEY_SESSION_ID, -1L)
        if (sessionId <= 0L) return Result.failure()
        val database = LectureDatabase(applicationContext)
        var activeBatch = -1
        return try {
            val blocks = database.noteAuditSources(sessionId)
            check(blocks.isNotEmpty()) { "No transcript blocks are available for audit." }
            val batches = NoteAuditPipeline.createBatches(blocks)
            check(batches.isNotEmpty()) { "No semantic audit batches could be created." }
            val previousState = database.jobState(sessionId)
            val assignment = NotesRuntimeSelection(applicationContext).freezeForStage(sessionId, NotesRuntimeStage.SEMANTIC_AUDIT, freshRun = previousState == "NOTES_READY")
            database.prepareNoteAudit(sessionId, batches, forceFresh = previousState == "NOTES_READY")
            database.updateJobState(sessionId, "NOTES_AUDITING")
            setForeground(foregroundInfo("Preparing independent omission audit"))
            val records = database.noteAuditBatches(sessionId).associateBy { it.index }
            val pending = batches.filter { records[it.index]?.state != "COMPLETE" }
            val prompts = pending.map { it.index to NoteAuditPipeline.prompt(it) }
            NotesRuntimeRouter.generateBatches(
                applicationContext, assignment, prompts,
                onStarted = { index ->
                    activeBatch = index
                    database.markNoteAuditBatchRunning(sessionId, index)
                    setForeground(foregroundInfo("Auditing transcript · batch ${index + 1} of ${batches.size}"))
                    if (isStopped) throw CancellationException("The omission audit was stopped.")
                },
                onCompleted = { index, raw ->
                    NoteAuditPipeline.parseAndValidate(raw, batches[index].sourceBlockIds.toSet(), batches[index].blocks.filter { it.mappedNotes.isEmpty() }.map { it.blockId }.toSet())
                    database.completeNoteAuditBatch(sessionId, index, raw)
                    activeBatch = -1
                },
                stage = NotesRuntimeStage.SEMANTIC_AUDIT,
                sessionId = sessionId
            )
            val completed = database.noteAuditBatches(sessionId).associateBy { it.index }
            val outputs = batches.map { batch ->
                val raw = completed[batch.index]?.outputJson
                    ?: throw IllegalStateException("A semantic audit checkpoint is missing.")
                NoteAuditPipeline.parseAndValidate(raw, batch.sourceBlockIds.toSet(), batch.blocks.filter { it.mappedNotes.isEmpty() }.map { it.blockId }.toSet())
            }
            val findings = NoteAuditPipeline.assemble(outputs, blocks.map { it.blockId }.toSet())
            database.saveSemanticAudit(sessionId, findings)
            database.updateJobState(sessionId, "NOTES_READY")
            Result.success(androidx.work.Data.Builder()
                .putInt("blocks_reviewed", findings.size)
                .putInt("flagged_blocks", findings.count { it.status != "PRESERVED" })
                .build())
        } catch (cancelled: CancellationException) {
            database.updateJobState(sessionId, "NOTES_AUDIT_PAUSED", cancelled.message)
            Result.retry()
        } catch (error: Exception) {
            if (activeBatch >= 0) database.failNoteAuditBatch(sessionId, activeBatch, error.message)
            database.updateJobState(sessionId, "NOTES_AUDIT_FAILED", error.message)
            Result.failure(androidx.work.Data.Builder().putString("error", error.message).build())
        } finally {
            database.close()
        }
    }

    private suspend fun foregroundInfo(message: String): ForegroundInfo {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "LBN omission audit", NotificationManager.IMPORTANCE_LOW))
        }
        val notification: Notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("LBN Studio").setContentText(message)
            .setOngoing(true).setOnlyAlertOnce(true).build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(NOTIFICATION_ID, notification)
    }

    companion object {
        const val KEY_SESSION_ID = "session_id"
        private const val CHANNEL_ID = "lbn_notes_audit"
        private const val NOTIFICATION_ID = 7303
    }
}
