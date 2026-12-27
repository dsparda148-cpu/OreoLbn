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
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** Opt-in sequential benchmark over installed models. It never reads lecture data. */
class ModelBenchmarkWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val startedAt = System.currentTimeMillis()
        val report = JSONObject().put("suite_version", ModelBenchmarkPipeline.SUITE_VERSION)
            .put("prompt_version", ModelBenchmarkPipeline.PROMPT_VERSION)
            .put("runtime", "LiteRT-LM 0.16.1 / CPU").put("started_at", iso(startedAt))
            .put("models", JSONArray())
        return try {
            val models = CouncilModelRegistry(applicationContext).councilModels()
            check(models.isNotEmpty()) { "Import at least one local .litertlm model first." }
            setForeground(foregroundInfo("Preparing local model benchmark"))
            val cases = ModelBenchmarkPipeline.cases()
            models.forEachIndexed { modelIndex, model ->
                val modelStart = System.currentTimeMillis()
                val modelReport = JSONObject().put("id", model.id).put("display_name", model.displayName)
                    .put("sha256", sha256(model.file)).put("file_size_bytes", model.file.length())
                    .put("runtime", "LiteRT-LM 0.16.1 / CPU").put("cases", JSONArray())
                val caseStarts = mutableMapOf<Int, Long>()
                try {
                    LiteRtNotesRuntime.generateBatches(
                        applicationContext, model.file, cases.mapIndexed { index, item -> index to item.prompt },
                        onStarted = { index ->
                            caseStarts[index] = System.currentTimeMillis()
                            setForeground(foregroundInfo(
                                "Benchmarking " + model.displayName + " · model " + (modelIndex + 1) + "/" + models.size +
                                    " · case " + (index + 1) + "/" + cases.size
                            ))
                            if (isStopped) throw kotlinx.coroutines.CancellationException("Benchmark stopped.")
                        },
                        onCompleted = { index, raw ->
                            val elapsed = System.currentTimeMillis() - (caseStarts[index] ?: System.currentTimeMillis())
                            val result = ModelBenchmarkPipeline.evaluate(cases[index], raw)
                            modelReport.getJSONArray("cases").put(JSONObject()
                                .put("id", cases[index].id).put("category", cases[index].category)
                                .put("status", if (result.first) "PASS" else "FAIL")
                                .put("elapsed_ms", elapsed).put("output_chars", raw.length).put("detail", result.second))
                        }
                    )
                } catch (error: kotlinx.coroutines.CancellationException) { throw error }
                catch (error: Exception) {
                    modelReport.put("error", error.message ?: error.javaClass.simpleName)
                    val done = modelReport.getJSONArray("cases")
                    for (index in done.length() until cases.size) done.put(JSONObject()
                        .put("id", cases[index].id).put("category", cases[index].category)
                        .put("status", "NOT_RUN").put("elapsed_ms", 0).put("output_chars", 0)
                        .put("detail", "Stopped after an earlier runtime/model error."))
                }
                modelReport.put("elapsed_ms", System.currentTimeMillis() - modelStart)
                report.getJSONArray("models").put(modelReport)
            }
            val finished = System.currentTimeMillis()
            report.put("finished_at", iso(finished)).put("total_elapsed_ms", finished - startedAt)
            val dir = File(applicationContext.filesDir, "reports").apply { mkdirs() }
            writeAtomic(File(dir, "model-benchmark-latest.json"), report.toString(2))
            writeAtomic(File(dir, "model-benchmark-" + startedAt + ".json"), report.toString(2))
            Result.success()
        } catch (error: kotlinx.coroutines.CancellationException) { Result.retry() }
        catch (error: Exception) {
            Result.failure(androidx.work.Data.Builder().putString("error", error.message).build())
        }
    }

    private fun writeAtomic(target: File, content: String) {
        val staged = File(target.parentFile, target.name + ".incoming")
        FileOutputStream(staged).use { out -> out.write(content.toByteArray(Charsets.UTF_8)); out.fd.sync() }
        if (!staged.renameTo(target)) {
            staged.copyTo(target, overwrite = true)
            check(staged.delete()) { "Could not finalize benchmark report." }
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun iso(time: Long): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US).format(Date(time))

    private suspend fun foregroundInfo(message: String): ForegroundInfo {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "LBN model benchmarking", NotificationManager.IMPORTANCE_LOW))
        }
        val notification: Notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle("LBN Studio · Model benchmark")
            .setContentText(message).setOngoing(true).setOnlyAlertOnce(true).build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(NOTIFICATION_ID, notification)
    }

    companion object {
        private const val CHANNEL_ID = "lbn_model_benchmark"
        private const val NOTIFICATION_ID = 7305
    }
}
