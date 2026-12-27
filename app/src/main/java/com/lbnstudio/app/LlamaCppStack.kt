package com.lbnstudio.app

import android.content.Context
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal class LlamaCppNative {
    external fun nativeCreate(modelPath:String,contextSize:Int,threads:Int):Long
    external fun nativeGenerate(handle:Long,systemPrompt:String,userPrompt:String,maxTokens:Int):String
    external fun nativeClose(handle:Long)
    companion object { init { System.loadLibrary("lbn_llama") } }
}
object LlamaCppRuntime {
    const val RUNTIME_VERSION="llama.cpp a7309679"
    suspend fun validate(file:File):String=generate(file,"You are a local model readiness checker.","Reply with exactly: LBN_LLAMA_READY",2048,48)
        .also{check(it.contains("LBN_LLAMA_READY")){"Readiness phrase not returned: "+it.take(160)}}
    suspend fun generateBatches(
        file:File,
        prompts:List<Pair<Int,String>>,
        onStarted:suspend(Int)->Unit,
        onCompleted:suspend(Int,String)->Unit,
        context:Int=4096,
        maxTokens:Int=2048
    )=withContext(Dispatchers.IO){
        require(file.isFile&&file.canRead()){"GGUF model is missing or unreadable."}
        val native=LlamaCppNative()
        val handle=native.nativeCreate(file.absolutePath,context.coerceIn(512,32768),4)
        check(handle!=0L){"llama.cpp could not create a model session."}
        try {
            for((index,prompt) in prompts){
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                onStarted(index)
                val response=native.nativeGenerate(handle,
                    "You are LBN Studio's private offline lecture-notes engine. Use only supplied source material.",
                    prompt,maxTokens.coerceIn(1,8192))
                check(response.isNotBlank()){"The llama.cpp notes model returned an empty batch."}
                onCompleted(index,response)
            }
        } finally { native.nativeClose(handle) }
    }

    suspend fun generate(file:File,system:String,prompt:String,context:Int=4096,maxTokens:Int=1024):String=withContext(Dispatchers.IO){
        require(file.isFile&&file.canRead()){"GGUF model is missing or unreadable."}
        val native=LlamaCppNative();val handle=native.nativeCreate(file.absolutePath,context.coerceIn(512,32768),4)
        check(handle!=0L){"llama.cpp could not create a model session."}
        try{native.nativeGenerate(handle,system,prompt,maxTokens.coerceIn(1,8192))}finally{native.nativeClose(handle)}
    }
}
data class GgufModelInfo(val file:File,val sizeBytes:Long,val sha256:String,val version:Int)
class GgufModelFiles(context:Context){
    private val app=context.applicationContext
    private val dir=File(app.filesDir,"models/gguf").apply{mkdirs()}
    private val preferences=app.getSharedPreferences("lbn_gguf_model_fingerprint",Context.MODE_PRIVATE)
    val modelFile:File get()=File(dir,MODEL_FILE)
    fun isReady()=modelFile.isFile&&modelFile.length()>8L&&runCatching{readHeader(modelFile)}.isSuccess
    fun install(source:File):GgufModelInfo{
        require(source.isFile&&source.length()>8L){"GGUF file is empty or truncated."};val version=readHeader(source)
        val staged=File(dir,MODEL_FILE+".incoming");val backup=File(dir,MODEL_FILE+".previous");staged.delete()
        FileInputStream(source).use{i->FileOutputStream(staged).use{o->i.copyTo(o);o.fd.sync()}}
        try{check(readHeader(staged)==version);backup.delete()
            if(modelFile.exists()&&!modelFile.renameTo(backup))throw IllegalStateException("Could not preserve previous GGUF model.")
            if(!staged.renameTo(modelFile)){if(backup.exists())backup.renameTo(modelFile);throw IllegalStateException("Could not activate GGUF model.")};backup.delete()
        }catch(e:Exception){staged.delete();if(!modelFile.exists()&&backup.exists())backup.renameTo(modelFile);throw e}
        preferences.edit().remove("sha256").remove("length").remove("modified").commit()
        File(app.filesDir,"reports/llama-model-smoke-test-latest.txt").delete()
        return info()
    }
    fun info():GgufModelInfo{
        check(isReady()){"No valid GGUF model installed."}
        val length=modelFile.length();val modified=modelFile.lastModified()
        val cached=preferences.getString("sha256",null)
        val digest=if(cached!=null&&preferences.getLong("length",-1L)==length&&preferences.getLong("modified",-1L)==modified) cached
            else hash(modelFile).also{preferences.edit().putString("sha256",it).putLong("length",length).putLong("modified",modified).commit()}
        return GgufModelInfo(modelFile,length,digest,readHeader(modelFile))
    }
    private fun hash(f:File):String{val d=MessageDigest.getInstance("SHA-256");FileInputStream(f).use{i->val b=ByteArray(65536);while(true){val n=i.read(b);if(n<0)break;d.update(b,0,n)}};return d.digest().joinToString(""){"%02x".format(it)}}
    companion object{
        const val MODEL_FILE="primary-model.gguf"
        fun readHeader(f:File):Int{val b=ByteArray(8);FileInputStream(f).use{i->var p=0;while(p<8){val n=i.read(b,p,8-p);if(n<0)throw IllegalArgumentException("Truncated GGUF header.");p+=n}}
            require(b[0]==0x47.toByte()&&b[1]==0x47.toByte()&&b[2]==0x55.toByte()&&b[3]==0x46.toByte()){"Invalid GGUF magic."}
            val v=(b[4].toInt().and(255)).or((b[5].toInt().and(255)).shl(8)).or((b[6].toInt().and(255)).shl(16)).or((b[7].toInt().and(255)).shl(24))
            require(v in 1..3){"Unsupported GGUF version: "+v};return v}
    }
}
class LlamaModelSmokeTestWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params){
    override suspend fun doWork():Result=try{
        setForeground(foregroundInfo("Loading GGUF model; memory use may be substantial"))
        val info=GgufModelFiles(applicationContext).info();val answer=LlamaCppRuntime.validate(info.file)
        val report="LBN llama.cpp smoke test\nRuntime: "+LlamaCppRuntime.RUNTIME_VERSION+"\nGGUF version: "+info.version+
            "\nFile size: "+info.sizeBytes+"\nSHA-256: "+info.sha256+"\nResult: PASS\nResponse: "+answer
        val dir=File(applicationContext.filesDir,"reports").apply{mkdirs()};File(dir,"llama-model-smoke-test-latest.txt").writeText(report,Charsets.UTF_8);Result.success()
    }catch(e:CancellationException){Result.retry()}catch(e:Exception){
        val dir=File(applicationContext.filesDir,"reports").apply{mkdirs()};File(dir,"llama-model-smoke-test-latest.txt").writeText("Result: FAIL\n"+(e.message?:e.javaClass.simpleName),Charsets.UTF_8)
        Result.failure(androidx.work.Data.Builder().putString("error",e.message).build())}
    private suspend fun foregroundInfo(message:String):ForegroundInfo{
        val m=applicationContext.getSystemService(Context.NOTIFICATION_SERVICE)as NotificationManager
        if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.O)m.createNotificationChannel(NotificationChannel(CHANNEL,"LBN llama.cpp test",NotificationManager.IMPORTANCE_LOW))
        val n:Notification=NotificationCompat.Builder(applicationContext,CHANNEL).setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("LBN Studio · llama.cpp").setContentText(message).setOngoing(true).setOnlyAlertOnce(true).build()
        return if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.Q)ForegroundInfo(ID,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)else ForegroundInfo(ID,n)}
    companion object{const val UNIQUE_WORK="lbn-llama-gguf-smoke-test";private const val CHANNEL="lbn_llama_model_test";private const val ID=7306}
}
