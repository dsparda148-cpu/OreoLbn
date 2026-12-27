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

/** Runs two different local model files in sequential, independently checkpointed passes. */
class NotesCouncilWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val sessionId = inputData.getLong(KEY_SESSION_ID, -1L)
        if (sessionId <= 0L) return Result.failure()
        val database = LectureDatabase(applicationContext)
        var activeBatch = -1
        return try {
            val models = CouncilModelRegistry(applicationContext).councilModels()
            check(models.size >= 2) {
                "A genuine multi-model council needs two different installed local models. Import an additional council model first."
            }
            val previous = database.jobState(sessionId)
            val assignment = CouncilModelSelection(applicationContext)
                .assignmentForSession(sessionId, models, freshRun = previous == "NOTES_READY")
            val firstModel = models.firstOrNull { it.id == assignment.fidelityModelId }
                ?: error("The assigned fidelity model is unavailable.")
            val secondModel = models.firstOrNull { it.id == assignment.criticalModelId }
                ?: error("The assigned skeptical-claim model is unavailable.")
            check(firstModel.file.canonicalPath != secondModel.file.canonicalPath) {
                "Council reviewers must use different model files."
            }
            check(database.notesMarkdown(sessionId) != null) {
                "Generate complete notes before running the council."
            }
            val blocks = database.noteAuditSources(sessionId)
            check(blocks.isNotEmpty()) { "No transcript blocks are available." }
            val batches = NoteAuditPipeline.createBatches(blocks)
            check(batches.isNotEmpty()) { "No council batches could be created." }

            database.prepareNoteCouncil(sessionId, batches, forceFresh = previous == "NOTES_READY")
            database.updateJobState(sessionId, "NOTES_COUNCIL_REVIEWING")
            setForeground(foregroundInfo("Preparing two-model local review council"))

            suspend fun runPass(model: CouncilModelEntry, reviewer: String, passNumber: Int) {
                val saved = database.noteCouncilBatches(sessionId).associateBy { it.index }
                val prompts = batches.mapNotNull { batch ->
                    val record = saved[batch.index]
                    val complete = if (reviewer == NoteCouncilPipeline.REVIEWER_FIDELITY)
                        record?.firstOutput != null else record?.secondOutput != null
                    if (complete) null else batch.index to NoteCouncilPipeline.prompt(batch, reviewer)
                }
                if (prompts.isEmpty()) return
                val stage = if (reviewer == NoteCouncilPipeline.REVIEWER_FIDELITY)
                    NotesRuntimeStage.FIDELITY_REVIEW else NotesRuntimeStage.SKEPTICAL_REVIEW
                val assignmentForRole = NotesRuntimeAssignment(
                    NotesRuntimeKind.LITERT_LM, model.file,
                    CouncilModelRegistry(applicationContext).fingerprint(model.file), stage
                )
                NotesRuntimeRouter.generateBatches(
                    applicationContext, assignmentForRole, prompts,
                    onStarted = { index ->
                        activeBatch = index
                        database.markNoteCouncilBatchRunning(sessionId, index)
                        setForeground(foregroundInfo(
                            "Model council · ${model.displayName} · pass $passNumber of 2 · batch ${index + 1}/${batches.size}"
                        ))
                        if (isStopped) throw CancellationException("The council review was stopped.")
                    },
                    onCompleted = { index, raw ->
                        val batch = batches[index]
                        val noNotes = batch.blocks.filter { it.mappedNotes.isEmpty() }.map { it.blockId }.toSet()
                        NoteCouncilPipeline.parseAndValidate(raw, reviewer, batch.sourceBlockIds.toSet(), noNotes)
                        database.completeNoteCouncilReview(sessionId, index, reviewer, raw)
                        activeBatch = -1
                    },
                    stage = stage,
                    sessionId = sessionId
                )
            }

            // Each LiteRT-LM engine closes before the next model is initialized.
            runPass(firstModel, NoteCouncilPipeline.REVIEWER_FIDELITY, 1)
            runPass(secondModel, NoteCouncilPipeline.REVIEWER_CRITICAL, 2)

            val completed = database.noteCouncilBatches(sessionId).associateBy { it.index }
            val paired = batches.map { batch ->
                val record = completed[batch.index] ?: error("A council batch checkpoint is missing.")
                val noNotes = batch.blocks.filter { it.mappedNotes.isEmpty() }.map { it.blockId }.toSet()
                val first = NoteCouncilPipeline.parseAndValidate(
                    record.firstOutput ?: error("Fidelity review checkpoint missing."),
                    NoteCouncilPipeline.REVIEWER_FIDELITY, batch.sourceBlockIds.toSet(), noNotes
                )
                val second = NoteCouncilPipeline.parseAndValidate(
                    record.secondOutput ?: error("Critical review checkpoint missing."),
                    NoteCouncilPipeline.REVIEWER_CRITICAL, batch.sourceBlockIds.toSet(), noNotes
                )
                first to second
            }
            database.saveNoteCouncilReport(
                sessionId,
                NoteCouncilPipeline.report(paired, firstModel.displayName, secondModel.displayName)
            )
            database.updateJobState(sessionId, "NOTES_READY")
            Result.success()
        } catch (cancelled: CancellationException) {
            database.updateJobState(sessionId, "NOTES_COUNCIL_PAUSED", cancelled.message)
            Result.retry()
        } catch (error: Exception) {
            if (activeBatch >= 0) database.failNoteCouncilBatch(sessionId, activeBatch, error.message)
            database.updateJobState(sessionId, "NOTES_COUNCIL_FAILED", error.message)
            Result.failure(androidx.work.Data.Builder().putString("error", error.message).build())
        } finally {
            database.close()
        }
    }

    private suspend fun foregroundInfo(message: String): ForegroundInfo {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "LBN multi-model council", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification: Notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("LBN Studio")
            .setContentText(message)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(NOTIFICATION_ID, notification)
    }

    companion object {
        const val KEY_SESSION_ID = "session_id"
        private const val CHANNEL_ID = "lbn_multi_model_council"
        private const val NOTIFICATION_ID = 7304
    }
}
