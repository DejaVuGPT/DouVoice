package app.douvoice.ime

import android.app.Application
import android.app.job.*
import android.content.*
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors

class VoiceApplication:Application(){
    private val listener=SharedPreferences.OnSharedPreferenceChangeListener{_,key->
        if(key=="vocab" || key==TermCorrections.PREF || key==LearningStore.PREF) LocalBackup.dirty(this)
    }
    override fun onCreate(){
        super.onCreate()
        Setup.prefs(this).registerOnSharedPreferenceChangeListener(listener)
        if(LocalBackup.enabled(this)){
            LocalBackup.schedule(this)
            LocalBackup.dirty(this)
        }
    }
}

class DailyBackup:JobService(){
    override fun onStartJob(params:JobParameters):Boolean{
        if(!LocalBackup.enabled(this))return false
        LocalBackup.save(this,false){jobFinished(params,!it)}
        return true
    }
    override fun onStopJob(params:JobParameters)=LocalBackup.enabled(this)
}

internal object LocalBackup {
    const val JOB=7901
    const val DAY=86400000L
    private val main=Handler(Looper.getMainLooper())
    val worker=Executors.newSingleThreadExecutor()
    fun prefs(c:Context)=c.getSharedPreferences("backup079",Context.MODE_PRIVATE)
    fun enabled(c:Context)=Build.VERSION.SDK_INT>=29 && prefs(c).getBoolean("auto",false)
    fun format(time:Long)=SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.CHINA).format(Date(time))
    fun fileName()=SimpleDateFormat("yyyyMMdd-HHmmss-SSS",Locale.ROOT).format(Date())+"-DouVoice.dvbackup"
    fun schedule(c:Context){
        val scheduler=c.getSystemService(JobScheduler::class.java)
        if(!enabled(c)){scheduler.cancel(JOB);return}
        if(scheduler.getPendingJob(JOB)==null){
            val ok=runCatching{scheduler.schedule(JobInfo.Builder(JOB,ComponentName(c,DailyBackup::class.java))
                .setPeriodic(DAY).setPersisted(true).build())==JobScheduler.RESULT_SUCCESS}.getOrDefault(false)
            prefs(c).edit().putBoolean("scheduled",ok).apply()
        }
    }
    private var deferred:Runnable?=null
    fun dirty(c:Context){
        val app=c.applicationContext
        if(!enabled(app))return
        main.post{
            deferred?.let{main.removeCallbacks(it)}
            deferred=Runnable{if(enabled(app))save(app,false){}}
            main.postDelayed(deferred!!,1800)
        }
    }
    fun save(context:Context,manual:Boolean,finished:(Boolean)->Unit){
        val c=context.applicationContext
        fun finish(ok:Boolean){
            prefs(c).edit().putBoolean("failed",!ok).apply()
            finished(ok)
        }
        VoiceBook.snapshot(c,{finish(false)}){archive->
            worker.execute{
                val ok=runCatching {
                    if(manual || enabled(c))publish(c,archive,manual)
                }.isSuccess
                main.post{finish(ok)}
            }
        }
    }
    private fun same(c:Context,uri:Uri,bytes:ByteArray)=runCatching{
        c.contentResolver.openInputStream(uri)!!.use{stream->
            val buffer=ByteArray(16384)
            var at=0
            while(at<bytes.size){
                val n=stream.read(buffer,0,minOf(buffer.size,bytes.size-at))
                if(n<=0)return@use false
                for(i in 0 until n)if(buffer[i]!=bytes[at+i])return@use false
                at+=n
            }
            stream.read()==-1
        }
    }.getOrDefault(false)
    @android.annotation.TargetApi(29)
    private fun publish(c:Context,a:MemoArchive,manual:Boolean){
        check(Build.VERSION.SDK_INT>=29)
        val p=prefs(c)
        val r=c.contentResolver
        val bytes=a.bytes()
        val now=System.currentTimeMillis()
        val last=p.getLong("time",0)
        val previous=p.getString("uri",null)
        if(!manual && previous!=null && now-last in 0 until DAY && format(last).take(10)==format(now).take(10)
            && same(c,Uri.parse(previous),bytes))return
        val name=fileName()
        val path="Download/DouVoice/"
        val uri=checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
            put("_display_name",name);put("relative_path",path);put("mime_type","application/octet-stream");put("is_pending",1)
        }))
        try {
            checkNotNull(r.openOutputStream(uri,"w")).use{it.write(bytes)}
            check(same(c,uri,bytes))
            check(r.update(uri,ContentValues().apply{put("is_pending",0)},null,null)==1)
        }catch(e:Exception){runCatching{r.delete(uri,null,null)};throw e}
        val actual=r.query(uri,arrayOf("_display_name"),null,null,null)?.use{if(it.moveToFirst())it.getString(0)else null}?:name
        val editor=p.edit().putString("uri",uri.toString()).putString("name",actual).putLong("time",now)
            .putInt("notes",a.notes.size).putInt("words",a.words)
        val history=p.getStringSet("managed",emptySet()).orEmpty().toMutableSet()
        // Only rotate auto snapshots created by this installation. Never delete manual or imported files.
        if(!manual){
            for(item in history.toList()){
                val parts=item.split('|',limit=3)
                if(parts.size!=3)continue
                val t=parts[0].toLongOrNull()?:continue
                if(now-t < 30*DAY && (format(t).take(10)!=format(now).take(10) || t>=now ||
                    a.notes.isEmpty() && a.words==0))continue
                val old=Uri.parse(parts[1])
                if(old==uri)continue
                runCatching {
                    r.query(old,arrayOf("_display_name","relative_path","owner_package_name"),null,null,null)?.use{
                        if(it.moveToFirst() && it.getString(0)==parts[2] && it.getString(1)==path && it.getString(2)==c.packageName)
                            r.delete(old,null,null)
                    }
                    history.remove(item)
                }
            }
            history.add("$now|$uri|$actual")
        }
        editor.putStringSet("managed",history).commit()
    }
}
