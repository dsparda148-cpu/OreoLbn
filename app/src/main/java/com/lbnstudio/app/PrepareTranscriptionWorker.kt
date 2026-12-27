package com.lbnstudio.app

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import java.io.File

/** Recoverable local audio preparation; each completed chunk is persisted immediately. */
class PrepareTranscriptionWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val sessionId = inputData.getLong(KEY_SESSION_ID, -1L)
        if (sessionId <= 0L) return Result.failure()
        val database = LectureDatabase(applicationContext)
        return try {
            database.updateJobState(sessionId, "PREPARING_AUDIO")
            val tasks = database.pendingChunks(sessionId)
            val outputDir = File(applicationContext.filesDir, "processing/" + sessionId).apply { mkdirs() }
            for (task in tasks) {
                if (isStopped) return Result.retry()
                val filename = "chunk_" + task.sequence.toString().padStart(5, '0') + ".m4a"
                val output = File(outputDir, filename)
                if (!output.isFile || output.length() == 0L) {
                    output.delete()
                    try {
                        AudioSegmenter.extract(task.audioPath, output.absolutePath, task.startMs, task.endMs)
                    } catch (error: Exception) {
                        output.delete()
                        database.updateJobState(sessionId, "AUDIO_PREPARATION_FAILED", error.message)
                        return Result.failure()
                    }
                }
                database.markChunkReady(task.id, output.absolutePath)
            }
            database.updateJobState(sessionId, "AUDIO_READY")
            Result.success()
        } catch (error: Exception) {
            database.updateJobState(sessionId, "AUDIO_PREPARATION_RETRY", error.message)
            Result.retry()
        } finally {
            database.close()
        }
    }

    companion object { const val KEY_SESSION_ID = "session_id" }
}
