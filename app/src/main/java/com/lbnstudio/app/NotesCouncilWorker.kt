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

/** Two isolated local review passes, checkpointed independently for resumable council runs. */
class NotesCouncilWorker(appContext:Context,params:WorkerParameters):CoroutineWorker(appContext,params){
 override suspend fun doWork():Result{
  val sessionId=inputData.getLong(KEY_SESSION_ID,-1L);if(sessionId<=0L)return Result.failure()
  val database=LectureDatabase(applicationContext);var activeBatch=-1
  return try{
   val model=NotesModelFiles(applicationContext);check(model.isReady()){"Import an offline notes model before running the council."}
   check(database.notesMarkdown(sessionId)!=null){"Generate complete notes before running the council."}
   val blocks=database.noteAuditSources(sessionId);check(blocks.isNotEmpty()){"No transcript blocks are available."}
   val batches=NoteAuditPipeline.createBatches(blocks);check(batches.isNotEmpty()){"No council batches could be created."}
   val previous=database.jobState(sessionId)
   database.prepareNoteCouncil(sessionId,batches,forceFresh=previous=="NOTES_READY")
   database.updateJobState(sessionId,"NOTES_COUNCIL_REVIEWING")
   setForeground(foregroundInfo("Preparing independent review passes"))
   val records=database.noteCouncilBatches(sessionId).associateBy{it.index}
   val prompts=mutableListOf<Pair<Int,String>>()
   batches.forEach{batch->
    val record=records[batch.index]
    if(record?.firstOutput==null)prompts.add(batch.index*2 to NoteCouncilPipeline.prompt(batch,NoteCouncilPipeline.REVIEWER_FIDELITY))
    if(record?.secondOutput==null)prompts.add(batch.index*2+1 to NoteCouncilPipeline.prompt(batch,NoteCouncilPipeline.REVIEWER_CRITICAL))
   }
   LiteRtNotesRuntime.generateBatches(applicationContext,model.modelFile,prompts,
    onStarted={key->
     activeBatch=key/2
     database.markNoteCouncilBatchRunning(sessionId,activeBatch)
     setForeground(foregroundInfo("Council review · batch "+(activeBatch+1)+" of "+batches.size+" · pass "+(if(key%2==0)1 else 2)+" of 2"))
     if(isStopped)throw CancellationException("The council review was stopped.")
    },
    onCompleted={key,raw->
     val batch=batches[key/2]
     val reviewer=if(key%2==0)NoteCouncilPipeline.REVIEWER_FIDELITY else NoteCouncilPipeline.REVIEWER_CRITICAL
     NoteCouncilPipeline.parseAndValidate(raw,reviewer,batch.sourceBlockIds.toSet(),batch.blocks.filter{it.mappedNotes.isEmpty()}.map{it.blockId}.toSet())
     database.completeNoteCouncilReview(sessionId,key/2,reviewer,raw)
     activeBatch=-1
    })
   val completed=database.noteCouncilBatches(sessionId).associateBy{it.index}
   val paired=batches.map{batch->
    val record=completed[batch.index]?:error("A council batch checkpoint is missing.")
    val noNotes=batch.blocks.filter{it.mappedNotes.isEmpty()}.map{it.blockId}.toSet()
    val a=NoteCouncilPipeline.parseAndValidate(record.firstOutput?:error("Fidelity review checkpoint missing."),NoteCouncilPipeline.REVIEWER_FIDELITY,batch.sourceBlockIds.toSet(),noNotes)
    val b=NoteCouncilPipeline.parseAndValidate(record.secondOutput?:error("Critical review checkpoint missing."),NoteCouncilPipeline.REVIEWER_CRITICAL,batch.sourceBlockIds.toSet(),noNotes)
    a to b
   }
   database.saveNoteCouncilReport(sessionId,NoteCouncilPipeline.report(paired))
   database.updateJobState(sessionId,"NOTES_READY")
   Result.success()
  }catch(cancelled:CancellationException){
   database.updateJobState(sessionId,"NOTES_COUNCIL_PAUSED",cancelled.message);Result.retry()
  }catch(error:Exception){
   if(activeBatch>=0)database.failNoteCouncilBatch(sessionId,activeBatch,error.message)
   database.updateJobState(sessionId,"NOTES_COUNCIL_FAILED",error.message)
   Result.failure(androidx.work.Data.Builder().putString("error",error.message).build())
  }finally{database.close()}
 }
 private suspend fun foregroundInfo(message:String):ForegroundInfo{
  val manager=applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
  if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.O)manager.createNotificationChannel(NotificationChannel(CHANNEL_ID,"LBN model council",NotificationManager.IMPORTANCE_LOW))
  val notification:Notification=NotificationCompat.Builder(applicationContext,CHANNEL_ID).setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle("LBN Studio").setContentText(message).setOngoing(true).setOnlyAlertOnce(true).build()
  return if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.Q)ForegroundInfo(NOTIFICATION_ID,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else ForegroundInfo(NOTIFICATION_ID,notification)
 }
 companion object{const val KEY_SESSION_ID="session_id";private const val CHANNEL_ID="lbn_model_council";private const val NOTIFICATION_ID=7304}
}
