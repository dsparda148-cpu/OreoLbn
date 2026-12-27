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
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.CancellationException

/** Sequential offline translation with durable per-chunk checkpoints. */
class TranscribeSessionWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val sessionId = inputData.getLong(KEY_SESSION_ID, -1L)
        if (sessionId <= 0L) return Result.failure()
        val model = WhisperModelFiles(applicationContext)
        if (!model.isReady()) return Result.failure()
        val database = LectureDatabase(applicationContext)
        var recognizer: OfflineRecognizer? = null
        return try {
            setForeground(foregroundInfo("Loading offline speech model"))
            database.updateJobState(sessionId, "TRANSCRIBING")
            val config = OfflineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate=AudioPcmDecoder.TARGET_SAMPLE_RATE, featureDim=80),
                modelConfig = OfflineModelConfig(
                    whisper = OfflineWhisperModelConfig(
                        encoder=model.encoder.absolutePath, decoder=model.decoder.absolutePath,
                        language="", task="translate", enableTokenTimestamps=true, enableSegmentTimestamps=true
                    ),
                    tokens=model.tokens.absolutePath, numThreads=2, provider="cpu"
                )
            )
            val engine = OfflineRecognizer(config=config)
            recognizer = engine
            val tasks = database.transcriptionTasks(sessionId)
            if (tasks.isEmpty() && database.transcribedChunkCount(sessionId)==0) {
                throw IllegalStateException("No prepared audio chunks are available to transcribe.")
            }
            for ((index,task) in tasks.withIndex()) {
                if (isStopped) {
                    database.updateJobState(sessionId,"TRANSCRIPTION_PAUSED","Stopped before the next audio chunk.")
                    return Result.retry()
                }
                setForeground(foregroundInfo("Transcribing chunk ${index+1} of ${tasks.size}"))
                val samples = AudioPcmDecoder.decode16kMono(task.audioPath) { isStopped }
                if (isStopped) throw CancellationException("Transcription was interrupted.")
                val stream = engine.createStream()
                val result = try {
                    stream.acceptWaveform(samples,AudioPcmDecoder.TARGET_SAMPLE_RATE)
                    engine.decode(stream)
                    engine.getResult(stream)
                } finally { stream.release() }
                val timing = TranscriptTiming.encode(result.tokens,result.timestamps,task.sequence,task.startMs,task.endMs)
                database.saveTranscriptChunk(task,result.text.trim(),timing)
                writeExports(database,sessionId)
                setProgress(androidx.work.Data.Builder().putInt("completed",index+1).putInt("total",tasks.size).build())
            }
            database.updateJobState(sessionId,"TRANSCRIPTION_READY")
            writeExports(database,sessionId)
            Result.success()
        } catch (cancelled: CancellationException) {
            database.updateJobState(sessionId,"TRANSCRIPTION_PAUSED",cancelled.message)
            throw cancelled
        } catch (error: Exception) {
            database.updateJobState(sessionId,"TRANSCRIPTION_FAILED",error.message)
            Result.failure()
        } finally {
            try { recognizer?.release() } catch (_: Exception) { }
            database.close()
        }
    }

    private suspend fun foregroundInfo(message: String): ForegroundInfo {
        val manager=applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT>=Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID,"LBN processing",NotificationManager.IMPORTANCE_LOW))
        }
        val notification: Notification=NotificationCompat.Builder(applicationContext,CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("LBN Studio")
            .setContentText(message).setOngoing(true).setOnlyAlertOnce(true).build()
        return if (Build.VERSION.SDK_INT>=Build.VERSION_CODES.Q)
            ForegroundInfo(NOTIFICATION_ID,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(NOTIFICATION_ID,notification)
    }

    private fun writeExports(database: LectureDatabase, sessionId: Long) {
        val dir=File(applicationContext.filesDir,"lectures/"+sessionId).apply { mkdirs() }
        writeAtomically(File(dir,"Transcript.txt"),database.transcriptText(sessionId))
        writeAtomically(File(dir,"Transcript.timing.json"),database.transcriptTimingJson(sessionId))
    }

    private fun writeAtomically(target: File, content: String) {
        val temp=File(target.parentFile,target.name+".tmp")
        FileOutputStream(temp).use { it.write(content.toByteArray(Charsets.UTF_8)); it.fd.sync() }
        try {
            Files.move(temp.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING)
        }
    }

    companion object {
        const val KEY_SESSION_ID="session_id"
        private const val CHANNEL_ID="lbn_processing"
        private const val NOTIFICATION_ID=7301
    }
}
