package com.lbnstudio.app

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/** Builds the source-mapped transcript structure as a recoverable local background job. */
class StructureTranscriptWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val sessionId = inputData.getLong(KEY_SESSION_ID, -1L)
        if (sessionId <= 0L) return Result.failure()
        val database = LectureDatabase(applicationContext)
        return try {
            database.updateJobState(sessionId, "STRUCTURING")
            val count = database.rebuildTranscriptStructure(sessionId)
            if (count == 0) throw IllegalStateException("No transcript text is available to structure.")
            database.updateJobState(sessionId, "STRUCTURE_READY")
            Result.success(androidx.work.Data.Builder().putInt("block_count", count).build())
        } catch (error: Exception) {
            database.updateJobState(sessionId, "STRUCTURE_FAILED", error.message)
            Result.failure(androidx.work.Data.Builder().putString("error", error.message).build())
        } finally {
            database.close()
        }
    }

    companion object {
        const val KEY_SESSION_ID = "session_id"
    }
}
