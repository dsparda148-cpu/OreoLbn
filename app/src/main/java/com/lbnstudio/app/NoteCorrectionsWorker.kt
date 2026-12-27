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

/** Sequential on-device proposals. Approval is required before any note is changed. */
class NoteCorrectionsWorker(appContext:Context,params:WorkerParameters):CoroutineWorker(appContext,params) {
 override suspend fun doWork():androidx.work.ListenableWorker.Result {
  val sessionId=inputData.getLong(KEY_SESSION_ID,-1L)
  if(sessionId<=0L)return Result.failure()
  val database=LectureDatabase(applicationContext)
  return try {
   val assignment=NotesRuntimeSelection(applicationContext).freezeForStage(sessionId,NotesRuntimeStage.CORRECTION,freshRun=false)
   val tasks=database.noteCorrectionTasks(sessionId)
   check(tasks.isNotEmpty()){"Run the semantic omission audit first. No actionable findings were found."}
   database.prepareNoteCorrectionProposals(sessionId)
   setForeground(foregroundInfo("Preparing transcript-grounded correction suggestions"))
   val prompts=tasks.mapIndexed{index,task->index to NoteCorrectionPipeline.prompt(task)}
   NotesRuntimeRouter.generateBatches(applicationContext,assignment,prompts,
    onStarted={index->
     setForeground(foregroundInfo("Drafting correction " + (index+1) + " of " + tasks.size))
     if(isStopped)throw CancellationException("Correction suggestions stopped.")
    },
    onCompleted={index,raw->database.saveNoteCorrectionProposal(sessionId,NoteCorrectionPipeline.parse(raw,tasks[index]))},
    stage=NotesRuntimeStage.CORRECTION,sessionId=sessionId
   )
   Result.success()
  } catch(cancelled:CancellationException){Result.retry()}
    catch(error:Exception){Result.failure(androidx.work.Data.Builder().putString("error",error.message).build())}
    finally{database.close()}
 }
 private suspend fun foregroundInfo(message:String):ForegroundInfo {
  val manager=applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
  if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.O)manager.createNotificationChannel(NotificationChannel(CHANNEL_ID,"LBN correction suggestions",NotificationManager.IMPORTANCE_LOW))
  val notification:Notification=NotificationCompat.Builder(applicationContext,CHANNEL_ID).setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle("LBN Studio").setContentText(message).setOngoing(true).setOnlyAlertOnce(true).build()
  return if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.Q)ForegroundInfo(NOTIFICATION_ID,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else ForegroundInfo(NOTIFICATION_ID,notification)
 }
 companion object {const val KEY_SESSION_ID="correction_session_id";private const val CHANNEL_ID="lbn_note_corrections";private const val NOTIFICATION_ID=7315}
}
