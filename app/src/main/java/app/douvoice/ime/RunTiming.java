package app.douvoice.ime;
import android.content.Context;
import android.os.SystemClock;
import java.util.concurrent.atomic.AtomicBoolean;
import static app.douvoice.ime.VoiceJournal.Step.*;
import static app.douvoice.ime.VoiceJournal.Reason.*;

/** One dictation, from opening the entry point to fill confirmation or termination. */
final class RunTiming {
 final Context context;
 final long id,start;
 final boolean bubble;
 final AtomicBoolean ended=new AtomicBoolean();
 volatile long asr=-1;
 long polish=-1,insert=-1;
 RunTiming(Context c,long id,boolean bubble,long start){
  context=c.getApplicationContext();this.id=id;this.bubble=bubble;this.start=start;
 }
 static long now(){return SystemClock.elapsedRealtime();}
 synchronized void startAsr(){if(asr<0)asr=now();}
 synchronized void asr(VoiceJournal.Reason reason,int code){long at=asr;asr=-1;stage(TRANSCRIBE,reason,code,at);}
 void retry(boolean transcription,long elapsed){
  VoiceJournal.add(context,id,bubble,RETRY,transcription?RETRY_ASR:RETRY_POLISH,0,elapsed);
 }
 void stage(VoiceJournal.Step step,VoiceJournal.Reason reason,int code,long at){
  if(!ended.get())VoiceJournal.add(context,id,bubble,step,reason,code,at<0?-1:Math.max(0,now()-at));
 }
 void finish(VoiceJournal.Reason reason){
  if(ended.compareAndSet(false,true))VoiceJournal.add(context,id,bubble,TOTAL,reason,0,Math.max(0,now()-start));
 }
}
