package app.douvoice.ime;
import static app.douvoice.ime.VoiceJournal.Step.*;
import static app.douvoice.ime.VoiceJournal.Reason.*;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.inputmethodservice.InputMethodService;
import android.media.*;
import android.os.*;
import android.speech.*;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;

public final class VoiceIme extends InputMethodService {
 static final int IDLE=0, RECORD=1, WAIT=2, PROCESS=3;
 final Handler main=new Handler(Looper.getMainLooper());
 final ExecutorService worker=Executors.newSingleThreadExecutor();
 TextView status; Button mic,cancel;
 int state=IDLE;
 volatile int seq=0;
 volatile boolean capture=false;
 volatile boolean disposed;
 SpeechRecognizer sr;
 InputConnection target;
 Future<?> polishRequest;
 @Override public View onCreateInputView(){
  LinearLayout box=new LinearLayout(this); box.setOrientation(1);box.setPadding(dp(12),dp(9),dp(12),dp(10));box.setBackgroundColor(Color.rgb(21,36,42));
  status=new TextView(this);status.setTextColor(Color.WHITE);status.setTextSize(14);status.setPadding(dp(5),dp(4),dp(5),dp(9));status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);box.addView(status);
  mic=new Button(this);GradientDrawable green=new GradientDrawable();green.setColor(Color.rgb(112,245,189));green.setCornerRadius(dp(26));mic.setBackground(green);mic.setTextColor(Color.rgb(17,38,31));mic.setTypeface(null,Typeface.BOLD);mic.setAllCaps(false);box.addView(mic,new LinearLayout.LayoutParams(-1,dp(53)));mic.setOnClickListener(v->{if(state==IDLE)start();else if(state==RECORD)stop();});
  LinearLayout bar=new LinearLayout(this);box.addView(bar);
  addAction(bar,"切换键盘",()->getSystemService(InputMethodManager.class).showInputMethodPicker());
  cancel=addAction(bar,"取消",()->interrupt("已取消",CANCELLED));
  addAction(bar,"设置",()->startActivity(new Intent(this,Setup.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
  render(allowed()?"点一下开始说话，说完再点":"当前输入框不支持语音");return box;
 }
 Button addAction(LinearLayout bar,String title,Runnable act){
  Button b=new Button(this,null,android.R.attr.borderlessButtonStyle);b.setText(title);b.setTextColor(Color.WHITE);b.setAllCaps(false);bar.addView(b,new LinearLayout.LayoutParams(0,dp(47),1));b.setOnClickListener(v->act.run());return b;
 }
 int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
 static boolean accepts(int type){
  int k=type&InputType.TYPE_MASK_CLASS,v=type&InputType.TYPE_MASK_VARIATION;
  return k==InputType.TYPE_CLASS_TEXT&&v!=InputType.TYPE_TEXT_VARIATION_PASSWORD&&v!=InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD&&v!=InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD;
 }
 boolean allowed(){EditorInfo f=getCurrentInputEditorInfo();return f!=null&&accepts(f.inputType)&&getCurrentInputConnection()!=null;}
 void render(String s){if(status!=null){status.setText(s);mic.setText(state==RECORD?"结束并整理":state==WAIT?"正在转写…":state==PROCESS?"正在整理…":"开始说话");mic.setEnabled(state==RECORD||(state==IDLE&&allowed()));cancel.setEnabled(state!=IDLE);}}
 @Override public boolean onEvaluateFullscreenMode(){return false;}
 @Override public void onStartInput(EditorInfo info,boolean restart){super.onStartInput(info,restart);interrupt("",TARGET_CHANGED);}
 @Override public void onStartInputView(EditorInfo info,boolean restart){super.onStartInputView(info,restart);render(allowed()?"点一下开始说话，说完再点":"当前输入框不支持语音");}
 @Override public void onFinishInput(){interrupt("已离开输入框",TARGET_CHANGED);super.onFinishInput();}
 @Override public void onWindowHidden(){interrupt("已隐藏键盘",INTERRUPTED);super.onWindowHidden();}
 @Override public void onUpdateSelection(int a,int b,int c,int d,int e,int f){super.onUpdateSelection(a,b,c,d,e,f);if(state!=IDLE&&(a!=c||b!=d)&&a>=0&&b>=0)interrupt("光标已移动，未填入",TARGET_CHANGED);}
 @Override public void onDestroy(){disposed=true;interrupt("已停止",INTERRUPTED);worker.shutdownNow();super.onDestroy();}
 long task;RunTiming timing;
 void note(VoiceJournal.Step s,VoiceJournal.Reason r,int code){VoiceJournal.add(this,task,false,s,r,code);}
 void interrupt(String message,VoiceJournal.Reason r){if(state!=IDLE){if(state==WAIT)timing.asr(r,0);else timing.stage(state==PROCESS?POLISH:CAPTURE,r,0,state==PROCESS?timing.polish:-1);timing.finish(r);}invalidate(message);}
 void invalidate(String message){
  ++seq;capture=false;state=IDLE;target=null;
  if(polishRequest!=null){polishRequest.cancel(true);polishRequest=null;}
  if(sr!=null){SpeechRecognizer r=sr;sr=null;r.cancel();r.destroy();}
  if(!disposed)render(message);
 }
 boolean active(int job){return !disposed&&job==seq&&state!=IDLE;}
 void fail(int job,String message,VoiceJournal.Step phase,VoiceJournal.Reason reason,int code){if(active(job)){if(phase==TRANSCRIBE)timing.asr(reason,code);else note(phase,reason,code);timing.finish(reason);invalidate(message);}}
 void start(){
  if(!allowed())return;
  task=VoiceJournal.task();timing=new RunTiming(this,task,false,RunTiming.now());
  if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){note(CAPTURE,MIC_PERMISSION,0);timing.finish(MIC_PERMISSION);render("请打开设置，先允许麦克风");return;}
  android.content.SharedPreferences p=Setup.prefs(this);boolean cloud=p.getBoolean("cloud",false);
  String endpoint=p.getString("asr",Setup.WH),model=p.getString("am","whisper-1"),key=p.getString("ak","");
  if(cloud&&(!Echo.valid(endpoint,model,key))){note(TRANSCRIBE,ASR_SETTINGS,0);timing.finish(ASR_SETTINGS);render("请先设置语音转写 API 地址和模型");return;}
  target=getCurrentInputConnection();int job=++seq;state=RECORD; render(cloud?"录音中 · API 转写":"录音中 · 离线识别");
  if(cloud){capture=true;RunTiming run=timing;new Thread(()->record(job,run),"dou-audio").start();return;}
  if(Build.VERSION.SDK_INT<31||!SpeechRecognizer.isOnDeviceRecognitionAvailable(this)){fail(job,"系统没有离线识别服务，可配置语音转写 API",TRANSCRIBE,NO_OFFLINE_SERVICE,0);return;}
  try{
   sr=SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
   sr.setRecognitionListener(new RecognitionListener(){
    public void onReadyForSpeech(Bundle b){}
    public void onBeginningOfSpeech(){}
    public void onRmsChanged(float v){}
    public void onBufferReceived(byte[] b){}
    public void onEndOfSpeech(){if(active(job)&&state==RECORD){timing.startAsr();state=WAIT;render("正在转写…");}}
    public void onError(int error){fail(job,VoiceErrors.offline(error),TRANSCRIBE,ASR_OFFLINE_ERROR,error);}
    public void onPartialResults(Bundle b){}
    public void onEvent(int event,Bundle b){}
    public void onResults(Bundle b){
     if(!active(job)||state==PROCESS)return;java.util.ArrayList<String> options=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
     if(sr!=null){sr.destroy();sr=null;}
     handle(job,options==null||options.isEmpty()?"":options.get(0));
    }
   });
   main.postDelayed(()->{if(active(job)&&(state==RECORD||state==WAIT))fail(job,"离线识别超时，请重试",TRANSCRIBE,TIMEOUT,0);},65000);
   sr.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE,"zh-CN").putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true));
  }catch(Exception ex){fail(job,"离线识别无法启动，可配置语音转写 API",TRANSCRIBE,NO_OFFLINE_SERVICE,0);}
 }
 void stop(){if(state!=RECORD)return;timing.startAsr();state=WAIT;capture=false;render("正在转写…");if(sr!=null){try{sr.stopListening();}catch(Exception ex){fail(seq,"停止失败，未填入",CAPTURE,MIC_FAILED,0);}}}
 void record(int job,RunTiming run){
  AudioRecord rec=null;
  try{
   int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
   if(min<=0)throw new IOException();
   rec=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(6400,min));
   if(job!=seq)return;
   if(!capture){main.post(()->fail(job,"录音太短，请重试",CAPTURE,TOO_SHORT,0));return;}
   rec.startRecording();if(rec.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException();
   try(AudioSession session=new AudioSession(Setup.prefs(this))){
    while(job==seq&&capture&&session.size<session.pcm.length){
     int n=rec.read(session.pcm,session.size,Math.min(1600,session.pcm.length-session.size));
     if(n<=0)throw new IOException();
     if(job!=seq)return;
     session.append(n);
    }
    rec.stop();rec.release();rec=null;if(job!=seq)return;
    main.post(()->{if(active(job))stop();});
    if(session.size<3200){main.post(()->fail(job,"录音太短，请重试",CAPTURE,TOO_SHORT,0));return;}
    run.startAsr();session.retryObserver=ms->run.retry(true,ms);
    String out=session.result();
    main.post(()->handle(job,out));
   }catch(Exception ex){main.post(()->fail(job,VoiceErrors.api(ex),TRANSCRIBE,VoiceJournal.from(ex),VoiceJournal.code(ex)));}
  }catch(Exception ex){main.post(()->fail(job,"不能读取录音，请确认麦克风权限",CAPTURE,MIC_FAILED,0));}
  finally{if(rec!=null){try{rec.stop();}catch(Exception ignored){}rec.release();}}
 }
 void handle(int job,String raw){
  if(!active(job)||state==PROCESS)return;
  raw=raw==null?"":raw.trim();if(raw.isEmpty()){fail(job,"没听到有效文字，请重试",TRANSCRIBE,EMPTY_TRANSCRIPT,0);return;}
  timing.asr(COMPLETED,0);timing.polish=RunTiming.now();
  android.content.SharedPreferences p=Setup.prefs(this);
  final String transcript=TermCorrections.apply(raw,TermCorrections.read(p.getString(TermCorrections.PREF,"[]")));
  boolean enabled=p.getBoolean("clean",false);
  String url=p.getString("url",Setup.DS),key=p.getString("key",""),model=p.getString("model",""),vocab=p.getString("vocab","");
  boolean configured=Net.valid(url)&&!key.trim().isEmpty()&&!model.trim().isEmpty();
  String local=SpeechClean.clean(transcript);
  if(!enabled||!configured||SpeechClean.ready(local,vocab)){
   finishPolish(job,PolishResult.finish(transcript,enabled,configured,vocab,t->t));return;
  }
  state=PROCESS;render("AI 润色中…");
  long startedAt=android.os.SystemClock.elapsedRealtime();
  int budget=PolishBudget.TIMEOUT_MS;long deadline=PolishBudget.deadline(startedAt);
  String effort=PolishReasoning.saved(p.getString(PolishReasoning.PREF,"{}"),url,model);
  main.postDelayed(()->finishPolish(job,PolishResult.timeout(transcript).timed(startedAt)),budget);
  polishRequest=worker.submit(()->{if(job!=seq)return;
   PolishResult result=PolishResult.finish(transcript,true,true,vocab,t->Net.polish(url,key,model,t,vocab,"",PolishBudget.remaining(deadline,RunTiming.now()),effort));
   main.post(()->finishPolish(job,result.timed(startedAt)));
  });
 }
 void finishPolish(int job,PolishResult result){
  if(!active(job))return;
  timing.stage(POLISH,result.why,result.code,timing.polish);
  PolishResult.publish(result.status);Setup.statusChanged();
  EditorInfo e=getCurrentInputEditorInfo();
  boolean search=e!=null&&(e.imeOptions&EditorInfo.IME_MASK_ACTION)==EditorInfo.IME_ACTION_SEARCH;
  commit(job,SpeechPunctuation.forInput(result.text,search));
 }
 void commit(int job,String value){
  if(!active(job))return;
  timing.insert=RunTiming.now();
  InputConnection current=getCurrentInputConnection();boolean same=allowed()&&current==target;
  // Invalidate the session before updating the editor. Never send Enter or editor actions.
  invalidate("");
  if(!same){timing.stage(INSERT,TARGET_CHANGED,0,timing.insert);timing.finish(TARGET_CHANGED);BubbleCapture.stash(value);render("输入框已切换，可在豆豆语音复制草稿");return;}
  boolean ok=false;try{ok=current.commitText(value,1);}catch(RuntimeException ignored){}
  VoiceJournal.Reason outcome=ok?WRITE_REQUESTED:INPUT_REJECTED;
  timing.stage(INSERT,outcome,0,timing.insert);timing.finish(outcome);
  if(!ok)BubbleCapture.stash(value);
  render(ok?"":"应用未接收文字，可在豆豆语音复制草稿");
 }
}
