package app.douvoice.ime;
import static app.douvoice.ime.VoiceJournal.Step.*;
import static app.douvoice.ime.VoiceJournal.Reason.*;
import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.*;
import android.os.*;
import android.speech.*;
import android.view.*;
import android.widget.*;
import java.io.*;

public final class BubbleCapture extends Activity {
 static String recovery;
 static void stash(String text){
  recovery=text;Setup.statusChanged();
  new Handler(Looper.getMainLooper()).postDelayed(()->{if(recovery==text){recovery=null;Setup.statusChanged();}},120000);
 }
 final Handler h=new Handler(Looper.getMainLooper());
 volatile boolean closed,recording,stopping;
 boolean started,processing,delivered,failed;
 String pendingDelivery;
 long task; RunTiming timing; VoiceJournal.Step step=CAPTURE;
 int token; Button stop, cancel; SpeechRecognizer sr;
 SharedPreferences prefs;
 volatile AudioSession pending;
 PolishPlan plan;
 boolean enabled,configured;
 String vocab;
 java.util.List<TermCorrections.Entry> corrections;
 void setupEditor(){
  enabled=prefs.getBoolean("clean",false);vocab=prefs.getString("vocab","");
  corrections=TermCorrections.read(prefs.getString(TermCorrections.PREF,"[]"));
  String url=prefs.getString("url",Setup.DS),key=prefs.getString("key",""),model=prefs.getString("model","");
  configured=Net.valid(url)&&!key.trim().isEmpty()&&!model.trim().isEmpty();
  String style=getIntent().getStringExtra("style");
  String effort=PolishReasoning.saved(prefs.getString(PolishReasoning.PREF,"{}"),url,model);
  if(enabled&&configured)plan=new PolishPlan(t->Net.polish(
   url,key,model,t,FamiliarTerms.suggest(t,vocab),style==null?"":style,PolishBudget.remaining(polishUntil,RunTiming.now()),effort));
 }


 android.app.AlertDialog retryDialog;
 final Runnable expire=()->{
  if(retryDialog!=null&&retryDialog.isShowing()){
   retryDialog.dismiss();releaseAudio();fail("录音已超过两分钟，已从内存清除。",TRANSCRIBE,RETRY_EXPIRED,0);
  }
 };
 void releaseAudio(){AudioSession a=pending;pending=null;if(a!=null)a.close();}

 TextView stage;
 ProgressBar line;
 long since;
 volatile long polishUntil;
 void phase(String title){
  if(closed||failed||isFinishing())return;
  stage.setText(title);
  stop.setVisibility(View.GONE);
  line.setIndeterminate(true);
  line.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xFF8FF1CE));
 }
 void level(float v){
  if(recording&&!closed&&!stopping&&!failed&&since>0){
   line.setProgress(Math.round(100*v),true);
   long sec=(SystemClock.elapsedRealtime()-since)/1000;
   stage.setText((pending!=null&&pending.offline()?"断网录音  ":"录音中  ")+(sec/60)+":"+(sec%60<10?"0":"")+sec%60);
  }
 }

 @Override public void onCreate(Bundle b){
  super.onCreate(b);task=getIntent().getLongExtra("task",0);token=getIntent().getIntExtra("token",-1);
  timing=new RunTiming(this,task,true,getIntent().getLongExtra("startedAt",RunTiming.now()));
  if(Bubble.instance==null||!Bubble.instance.matches(token)){finish();return;}
  Bubble.instance.captureStarted(token);
  // The small, visible card grants foreground microphone access only while speaking.
  Window w=getWindow();w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
  w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
  w.setBackgroundDrawableResource(android.R.color.transparent);
  w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
  w.setGravity(Gravity.TOP|Gravity.LEFT);
  w.setWindowAnimations(0);
  int width=getResources().getDisplayMetrics().widthPixels;
  int x=getIntent().getIntExtra("x",dp(10));
  boolean right=x+getIntent().getIntExtra("bubbleSize",dp(54))/2>width/2;
  int span=Math.max(1,Math.min(dp(246),width-dp(12)));
  WindowManager.LayoutParams p=w.getAttributes();
  p.x=Math.max(0,Math.min(width-span,x-(right?span-dp(54):0)));
  p.y=Math.max(0,getIntent().getIntExtra("y",dp(100)));
  w.setAttributes(p);
  LinearLayout controls=new LinearLayout(this);
  GradientDrawable bg=new GradientDrawable();bg.setColor(0xF2102933);bg.setCornerRadius(dp(30));bg.setStroke(dp(1),0x4467DDB8);controls.setBackground(bg);
  controls.setGravity(Gravity.CENTER_VERTICAL);
  controls.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
  stop=action("✓","结束并填入",0xFF89EDC9);
  cancel=action("×","取消",0x00223244);
  stop.setTextColor(0xFF103731);stop.setEnabled(false);stop.setAlpha(.55f);
  stop.setOnClickListener(v->endRecording());
  cancel.setOnClickListener(v->{note(step,CANCELLED,0);timing.finish(CANCELLED);closed=true;recording=false;finish();});
  LinearLayout center=new LinearLayout(this);center.setOrientation(LinearLayout.VERTICAL);
  center.setGravity(Gravity.CENTER_VERTICAL);center.setPadding(dp(7),0,dp(7),0);
  View grip=new View(this);GradientDrawable gripInk=new GradientDrawable();
  gripInk.setColor(0x669EE5D2);gripInk.setCornerRadius(dp(2));grip.setBackground(gripInk);
  LinearLayout.LayoutParams gripSize=new LinearLayout.LayoutParams(dp(24),dp(3));
  gripSize.gravity=Gravity.CENTER_HORIZONTAL;center.addView(grip,gripSize);
  center.setOnTouchListener(new CardDrag(w,span,dp(54)));
  center.setContentDescription("按住卡片中间可移动录音卡");
  stage=new TextView(this);stage.setTextColor(Color.WHITE);stage.setTextSize(14);stage.setSingleLine(true);
  stage.setText("准备中");stage.setGravity(Gravity.CENTER);
  center.addView(stage,new LinearLayout.LayoutParams(-1,dp(26)));
  line=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
  line.setMax(100);line.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF8FF1CE));
  line.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF415960));
  center.addView(line,new LinearLayout.LayoutParams(-1,dp(8)));
  controls.addView(right?cancel:stop);controls.addView(center,new LinearLayout.LayoutParams(0,-1,1));controls.addView(right?stop:cancel);
  setContentView(controls);w.setLayout(span,dp(54));setFinishOnTouchOutside(false);
  if(android.animation.ValueAnimator.areAnimatorsEnabled()){
   controls.setAlpha(.35f);controls.setTranslationX(dp(right?10:-10));
   controls.animate().alpha(1f).translationX(0f).setDuration(145L)
    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
  }
  prefs=Setup.prefs(this);setupEditor();
  h.postDelayed(()->{if(!closed&&!processing&&recording)endRecording();},60000);
 }
 final class CardDrag implements View.OnTouchListener {
  final Window card;final int width,height,slop;
  float x,y;int baseX,baseY;boolean moving;
  CardDrag(Window card,int width,int height){
   this.card=card;this.width=width;this.height=height;
   slop=android.view.ViewConfiguration.get(BubbleCapture.this).getScaledTouchSlop();
  }
  @Override public boolean onTouch(View source,android.view.MotionEvent e){
   if(closed||failed||isFinishing())return false;
   WindowManager.LayoutParams p=card.getAttributes();
   switch(e.getActionMasked()){
    case android.view.MotionEvent.ACTION_DOWN:
     x=e.getRawX();y=e.getRawY();baseX=p.x;baseY=p.y;moving=false;return true;
    case android.view.MotionEvent.ACTION_MOVE:
     if(e.getPointerCount()!=1)return true;
     float dx=e.getRawX()-x,dy=e.getRawY()-y;
     moving=moving||Math.hypot(dx,dy)>slop;
     if(!moving)return true;
     android.util.DisplayMetrics d=getResources().getDisplayMetrics();
     p.x=CardBounds.move(baseX,dx,d.widthPixels,width,dp(5));
     p.y=CardBounds.move(baseY,dy,d.heightPixels,height,dp(10));
     card.setAttributes(p);
     return true;
    case android.view.MotionEvent.ACTION_UP:case android.view.MotionEvent.ACTION_CANCEL:
     moving=false;return true;
    default:return true;
   }
  }
 }
 Button action(String symbol,String description,int color){
  Button b=new Button(this);b.setText(symbol);b.setTextSize(23);b.setTextColor(Color.WHITE);
  b.setGravity(Gravity.CENTER);b.setPadding(0,0,0,0);b.setContentDescription(description);
  GradientDrawable bg=new GradientDrawable();bg.setShape(GradientDrawable.OVAL);
  bg.setColor(color);b.setBackground(bg);
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(48),dp(48));
  lp.setMargins(dp(3),dp(3),dp(3),dp(3));b.setLayoutParams(lp);return b;
 }
 int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 @Override protected void onResume(){
  super.onResume();if(started||isFinishing())return;started=true;
  if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){fail("请在豆豆语音中允许麦克风",CAPTURE,MIC_PERMISSION,0);return;}
  if(prefs.getBoolean("cloud",false)){
   if(!Echo.valid(prefs.getString("asr",Setup.WH),prefs.getString("am",""),prefs.getString("ak",""))){fail("请先填写语音转写 API 的地址和模型。",TRANSCRIBE,ASR_SETTINGS,0);return;}
   recording=true;new Thread(this::cloudRecording,"bubble-audio").start();return;
  }
  try{
   if(Build.VERSION.SDK_INT<31||!SpeechRecognizer.isOnDeviceRecognitionAvailable(this)){fail("手机没有可用的离线语音服务。请在设置配置语音转写 API。",TRANSCRIBE,NO_OFFLINE_SERVICE,0);return;}
   sr=SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
   sr.setRecognitionListener(new RecognitionListener(){
    public void onReadyForSpeech(Bundle b){listening();}
    public void onBeginningOfSpeech(){}
    public void onRmsChanged(float v){level(Math.max(0,Math.min(1,(v+2)/14)));}
    public void onBufferReceived(byte[] b){}
    public void onEndOfSpeech(){if(!closed&&!failed){timing.startAsr();stopping=true;recording=false;step=TRANSCRIBE;phase("转写中");}}
    public void onError(int e){if(!closed)fail(VoiceErrors.offline(e),TRANSCRIBE,ASR_OFFLINE_ERROR,e);}
    public void onPartialResults(Bundle b){}
    public void onEvent(int e,Bundle b){}
    public void onResults(Bundle b){java.util.ArrayList<String> a=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);handle(a==null||a.isEmpty()?"":a.get(0));}
   });
   sr.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE,"zh-CN").putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true));
   h.postDelayed(()->{if(!processing&&!closed&&!failed)fail("手机离线识别等待超时，请重试。",TRANSCRIBE,TIMEOUT,0);},65000);
  }catch(RuntimeException ex){fail("手机离线识别无法启动。请检查系统语音服务，或配置语音转写 API。",TRANSCRIBE,NO_OFFLINE_SERVICE,0);}
 }
 void listening(){if(closed||failed||stopping||isFinishing())return;recording=true;since=SystemClock.elapsedRealtime();level(0);tick();stop.setAlpha(1f);stop.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);stop.setEnabled(true);
 }
 void tick(){
  if(closed||!recording||stopping||failed||processing)return;
  level(line.getProgress()/100f);h.postDelayed(this::tick,500);
 }
 void endRecording(){
  if(closed||stopping||!recording)return;
  timing.startAsr();stopping=true;recording=false;step=TRANSCRIBE;phase("转写中");
  if(sr!=null)h.postDelayed(()->{if(!processing&&!closed&&!failed)fail("转写超时，未填入",TRANSCRIBE,TIMEOUT,0);},30000);
  if(sr!=null){try{sr.stopListening();}catch(RuntimeException e){fail("停止录音失败",CAPTURE,MIC_FAILED,0);}}
 }
 void cloudRecording(){
  AudioRecord audio=null;
  try{
   int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
   if(min<=0)throw new IOException();audio=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min,6400));
   if(closed)return; audio.startRecording();if(audio.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException();
   h.post(this::listening);
   AudioSession session=new AudioSession(prefs);
   session.retryObserver=ms->timing.retry(true,ms);
   pending=session;
   if(closed){session.close();return;}
   
    while(!closed&&recording&&session.size<session.pcm.length){
     int n=audio.read(session.pcm,session.size,Math.min(1600,session.pcm.length-session.size));
     if(n<=0)throw new IOException();
     if(closed)return;
     float volume=Levels.pcm(session.pcm,session.size,n);h.post(()->level(volume));
     session.append(n);
    }
    audio.stop();audio.release();audio=null;if(closed)return;
    h.post(this::endRecording);
    if(session.size<3200){h.post(()->fail("录音太短，请重试",CAPTURE,TOO_SHORT,0));return;}
    transcribe(session,false);
  }catch(Exception ex){if(!closed)h.post(()->fail("没有成功录音。请检查麦克风权限或关闭正在录音的应用。",CAPTURE,MIC_FAILED,0));}
  finally{if(audio!=null){try{audio.stop();}catch(Exception e){}audio.release();}}
 }
 void transcribe(AudioSession session,boolean manual){
  if(closed||session==null||session!=pending)return;
  timing.startAsr();
  if(session.offline()&&!manual)h.post(()->{if(!closed){note(TRANSCRIBE,RECONNECTING,0);phase("重新连接");}});
  try{
   String out=session.result(manual);
   h.post(()->{if(session==pending&&!closed){releaseAudio();handle(out);}});
  }catch(Exception ex){
   h.post(()->{
    if(closed||isFinishing()||session!=pending)return;
    if(AudioSession.transientFailure(ex))offerRetry(ex);
    else fail(VoiceErrors.api(ex),TRANSCRIBE,VoiceJournal.from(ex),VoiceJournal.code(ex));
   });
  }
 }
 void offerRetry(Exception ex){
  if(closed||isFinishing()||pending==null)return;
  timing.asr(VoiceJournal.from(ex),VoiceJournal.code(ex));
  stage.setText("待重试");line.setVisibility(View.INVISIBLE);
  getWindow().clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
  retryDialog=new android.app.AlertDialog.Builder(this)
   .setMessage(VoiceErrors.api(ex)+" 本次录音暂存在内存中，恢复网络后可在两分钟内重试，无需重说。")
   .setPositiveButton("重试",(dialog,which)->{
    h.removeCallbacks(expire);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
    line.setVisibility(View.VISIBLE);phase("重新转写");
    AudioSession session=pending;
    if(session!=null)new Thread(()->transcribe(session,true),"voice-retry").start();
   })
   .setNegativeButton("放弃录音",(dialog,which)->{note(TRANSCRIBE,CANCELLED,0);timing.finish(CANCELLED);closed=true;finish();})
   .setCancelable(false).show();
  h.postDelayed(expire,120000);
 }
 void handle(String raw){
  if(closed||failed||processing||isFinishing())return;raw=raw==null?"":raw.trim();
  if(raw.isEmpty()){fail("没听到有效文字",TRANSCRIBE,EMPTY_TRANSCRIPT,0);return;}
  timing.asr(COMPLETED,0);timing.polish=RunTiming.now();
  recording=false;processing=true;stop.setEnabled(false);
  if(sr!=null){sr.destroy();sr=null;}
  final String transcript=TermCorrections.apply(raw,corrections);
  String local=SpeechClean.clean(transcript);
  if(!enabled||!configured||SpeechClean.ready(local,vocab)){
   finishResult(PolishResult.finish(transcript,enabled,configured,vocab,t->t));return;
  }
  step=POLISH;phase("AI 润色中");
  long startedAt=SystemClock.elapsedRealtime();
  int budget=PolishBudget.TIMEOUT_MS;polishUntil=PolishBudget.deadline(startedAt);
  h.postDelayed(()->finishResult(PolishResult.timeout(transcript).timed(startedAt)),budget);
  new Thread(()->{
   if(closed)return;
   PolishResult result=PolishResult.finish(transcript,true,true,vocab,plan::finish);
   h.post(()->finishResult(result.timed(startedAt)));
  },"bubble-clean").start();
 }
 void finishResult(PolishResult result){if(closed||isFinishing()||delivered)return;
  if(plan!=null)plan.close();
  timing.stage(POLISH,result.why,result.code,timing.polish);
  PolishResult.publish(result.status);Setup.statusChanged();

  Bubble bubble=Bubble.instance;
  if(bubble!=null&&bubble.matches(token)){if(enabled)FamiliarTerms.learn(result.text);delivered=true;pendingDelivery=SpeechPunctuation.forInput(result.text,getIntent().getBooleanExtra("search",false));}
  if(!delivered)timing.finish(TARGET_CHANGED);
  finish();
 }
 void dispatchAfterStop(){
  if(pendingDelivery==null)return;
  String text=pendingDelivery;pendingDelivery=null;
  Bubble bubble=Bubble.instance;
  if(bubble!=null)bubble.deliver(token,text,task,timing);else timing.finish(TARGET_CHANGED);
 }
 void note(VoiceJournal.Step stage,VoiceJournal.Reason why,int code){VoiceJournal.add(this,task,true,stage,why,code);}
 void fail(String s,VoiceJournal.Step stage,VoiceJournal.Reason why,int code){
  if(closed||failed||isFinishing())return;
  if(stage==TRANSCRIBE)timing.asr(why,code);else note(stage,why,code);
  timing.finish(why);releaseAudio();failed=true;recording=false;this.stage.setText("");line.setVisibility(View.INVISIBLE);getWindow().clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
  new android.app.AlertDialog.Builder(this).setMessage(s)
    .setPositiveButton("关闭",(dialog,which)->finish())
    .setNegativeButton("设置",(dialog,which)->{
     boolean mic=checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED;
     startActivity(new Intent(this,Setup.class).putExtra("panel",mic?"check":"api"));finish();
    }).setOnCancelListener(dialog->finish()).show();
  stop.setVisibility(View.INVISIBLE);cancel.setVisibility(View.INVISIBLE);
  if(sr!=null){SpeechRecognizer r=sr;sr=null;try{r.cancel();r.destroy();}catch(RuntimeException ignored){}}
 }
 @Override protected void onStop(){if(!isFinishing()){if(!closed&&!failed&&!delivered)note(step,INTERRUPTED,0);finish();}super.onStop();if(delivered)dispatchAfterStop();}
 @Override protected void onDestroy(){closed=true;if(plan!=null)plan.close();recording=false;releaseAudio();if(retryDialog!=null)retryDialog.dismiss();if(sr!=null){sr.cancel();sr.destroy();sr=null;}
  h.removeCallbacksAndMessages(null);if(delivered)dispatchAfterStop();if(!delivered){timing.finish(INTERRUPTED);if(Bubble.instance!=null)Bubble.instance.aborted(token);}super.onDestroy();}
}
