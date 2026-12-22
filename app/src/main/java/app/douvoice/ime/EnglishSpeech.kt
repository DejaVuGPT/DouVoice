package app.douvoice.ime

import android.app.KeyguardManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import java.util.concurrent.Executors

internal object EnglishSpeech {
    private val main=Handler(Looper.getMainLooper())
    private val worker=Executors.newSingleThreadExecutor()
    private var engine:TextToSpeech?=null
    @Volatile private var generation=0L
    private var current:String?=null
    var listener:(()->Unit)?=null
    fun playing(value:String)=current==value
    fun stop(){
        generation++
        current=null
        val old=engine
        engine=null
        listener?.invoke()
        if(old!=null)worker.execute {
            runCatching {old.stop()}
            runCatching {old.shutdown()}
        }
    }
    // Queue only a completed translation. A new recording invalidates even pending initialization.
    fun enqueue(context:Context,text:String) {
        val app=context.applicationContext
        val token=generation
        main.post {if(generation==token)play(app,text)}
    }
    fun play(context:Context,text:String) {
        stop()
        val app=context.applicationContext
        fun locked()=app.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked!=false
        if(text.isBlank() || locked())return
        val id=generation
        current=text;listener?.invoke()
        val rate=Translate.rate(Setup.prefs(app).getInt(Translate.SPEED,100))
        val noVoice="没有可用的离线英语语音，请在系统文字转语音设置中下载英语语音包"
        val unavailable="语音引擎未就绪，请检查系统文字转语音服务"
        val failed="英文播放失败，请在输出语言中试听或检查系统语音引擎"
        fun finish(message:String?=null){
            main.post {
                if(generation==id){
                    stop()
                    if(message!=null) {
                        VoiceJournal.localFailure(app,if(message==failed)VoiceJournal.Reason.SPEECH_FAILURE else VoiceJournal.Reason.VOICE_UNAVAILABLE)
                        Toast.makeText(app,message,Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        val watchdog=Runnable { if(generation==id)finish(unavailable) }
        try {
            if(app.getSystemService(AudioManager::class.java)?.getStreamVolume(AudioManager.STREAM_MUSIC)==0)
                Toast.makeText(app,"媒体音量为零，请调高音量后再听",Toast.LENGTH_SHORT).show()
            main.postDelayed(watchdog,10000)
            engine=TextToSpeech(app){status->main.post ready@{
                if(id!=generation)return@ready
                val tts=engine
                if(status!=TextToSpeech.SUCCESS || tts==null)return@ready finish(unavailable)
                worker.execute start@{
                    try{
                        if(generation!=id || locked())return@start finish()
                        val choices=tts.voices.orEmpty().filter {
                            it.locale.language=="en" && !it.isNetworkConnectionRequired &&
                                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
                        }.sortedByDescending {it.locale.country=="US"}
                        if(choices.none { generation==id && tts.setVoice(it)==TextToSpeech.SUCCESS })return@start finish(noVoice)
                        tts.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        tts.setSpeechRate(rate)
                        val parts=Translate.speechParts(text,TextToSpeech.getMaxSpeechInputLength())
                        tts.setOnUtteranceProgressListener(object:UtteranceProgressListener(){
                            override fun onStart(key:String){ main.removeCallbacks(watchdog) }
                            override fun onDone(key:String){ if(key==parts.lastIndex.toString())finish() }
                            override fun onError(key:String){finish(failed)}
                            override fun onStop(key:String,interrupted:Boolean){finish()}
                        })
                        for((i,part) in parts.withIndex()){
                            if(id!=generation || locked())return@start finish()
                            if(tts.speak(part,TextToSpeech.QUEUE_ADD,null,i.toString())==TextToSpeech.ERROR)
                                return@start finish(failed)
                        }
                    }catch(_:RuntimeException){finish(failed)}
                }
            }}
        }catch(_:RuntimeException){finish(unavailable)}
    }
}
