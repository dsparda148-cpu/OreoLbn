package com.lbnstudio.app

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * Durable local preparation stage. This creates a recoverable chunk manifest;
 * it deliberately does not claim to perform transcription yet.
 */
class PrepareTranscriptionWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val sessionId = inputData.getLong(KEY_SESSION_ID, -1L)
        if (sessionId <= 0L) return Result.failure()
        return try {
            LectureDatabase(applicationContext).use { database ->
                database.prepareTranscriptionPlan(sessionId)
            }
            Result.success()
        } catch (error: IllegalStateException) {
            Result.failure()
        } catch (error: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val KEY_SESSION_ID = "session_id"
    }
}
