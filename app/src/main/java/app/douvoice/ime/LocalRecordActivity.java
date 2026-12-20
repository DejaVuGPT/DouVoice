package app.douvoice.ime;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Explicit local microphone recording. No network, accessibility traversal, or input insertion. */
public final class LocalRecordActivity extends Activity {
 static final String RECORDINGS_DIR = "recordings";
 static final int ASK_MIC = 92;
 static final long CONFIRM_DISCARD_MS = 2000, MAX_RECORD_MS = 60 * 60 * 1000L;
 static final int RED = 0xFFFF7777, INK = 0xFFEAF6F6, GREEN = 0xFF89EDC9;
 enum State { READY, RECORDING, REVIEW, DONE }
 private final Handler main = new Handler(Looper.getMainLooper());
 private State state = State.READY;
 private MediaRecorder recorder;
 private File draft;
 private long startedAt, duration, createdAt;
 private int launchId = -1;
 private boolean resumed, waitingForMic, startedBubble, startScheduled;
 private TextView stateText, timer;
 private Button primary, secondary;
 private AlertDialog confirm;
 private final Runnable tick = new Runnable(){
  @Override public void run(){
   if(state != State.RECORDING) return;
   if(!resumed || !hasWindowFocus() || !deviceReady()){ discard(false); return; }
   long used = SystemClock.elapsedRealtime() - startedAt;
   if(used >= MAX_RECORD_MS){ if(stopToReview()) stateText.setText("已达 1 小时，是否保存？"); return; }
   timer.setText(formatDuration(used));
   main.postDelayed(this, 250);
  }
 };

 @Override protected void onCreate(Bundle saved) {
  super.onCreate(saved);
  launchId = getIntent().getIntExtra("recordLaunchId",-1);
  if(saved != null || Bubble.instance == null){ finish(); return; }
  Window w = getWindow();
  w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
  w.setBackgroundDrawableResource(android.R.color.transparent);
  w.setGravity(Gravity.TOP | Gravity.LEFT);
  w.setWindowAnimations(0);
  setFinishOnTouchOutside(false);
  int width = getResources().getDisplayMetrics().widthPixels;
  int height = getResources().getDisplayMetrics().heightPixels;
  int span = Math.min(dp(292), width - dp(12));
  if(span < dp(172)) span = Math.max(dp(96),width - dp(4));
  int x = getIntent().getIntExtra("x", dp(10));
  int y = getIntent().getIntExtra("y", dp(120));
  boolean right = x + getIntent().getIntExtra("bubbleSize",dp(54))/2 > width / 2;
  WindowManager.LayoutParams lp = w.getAttributes();
  lp.x = Math.max(0, Math.min(width - span, x - (right ? span - dp(55) : 0)));
  lp.y = Math.max(0, Math.min(height - dp(116), y));
  w.setAttributes(lp);
  LinearLayout box = new LinearLayout(this);
  box.setOrientation(LinearLayout.VERTICAL);
  box.setPadding(dp(9), dp(5), dp(9), dp(5));
  GradientDrawable bg = new GradientDrawable();
  bg.setColor(0xFF152A35); bg.setCornerRadius(dp(18)); bg.setStroke(dp(1), 0xFF3A626A);
  box.setBackground(bg);
  LinearLayout headline = new LinearLayout(this);
  headline.setGravity(Gravity.CENTER_VERTICAL);
  stateText = new TextView(this); stateText.setTextColor(INK); stateText.setTextSize(14);
  stateText.setTypeface(null, Typeface.BOLD); stateText.setText("准备本地录音");
  stateText.setAccessibilityLiveRegion(TextView.ACCESSIBILITY_LIVE_REGION_POLITE);
  headline.addView(stateText, new LinearLayout.LayoutParams(0, -2, 1));
  timer = new TextView(this); timer.setTextColor(INK); timer.setTextSize(14);
  timer.setTypeface(Typeface.MONOSPACE); timer.setText("00:00");
  headline.addView(timer, new LinearLayout.LayoutParams(-2,-2));
  box.addView(headline,new LinearLayout.LayoutParams(-1,dp(29)));
  LinearLayout actions = new LinearLayout(this);
  primary = action("结束录音", GREEN, 0xFF102621);
  secondary = action("× 取消", 0xFF314A54, INK);
  primary.setEnabled(false);
  primary.setOnClickListener(v -> { if(state == State.RECORDING) stopToReview(); else if(state == State.REVIEW) saveDraft(); });
  secondary.setOnClickListener(v -> cancelGesture());
  actions.addView(primary, weighted(0,4));
  actions.addView(secondary, weighted(4,0));
  box.addView(actions);
  setContentView(box);
  w.setLayout(span, -2);
 }
 private int dp(int n){return Math.round(n * getResources().getDisplayMetrics().density);}
 private LinearLayout.LayoutParams weighted(int left, int right){
  LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(48), 1);
  p.setMargins(dp(left),0,dp(right),0); return p;
 }
 private Button action(String label,int bgColor,int fgColor){
  Button b = new Button(this);
  b.setText(label); b.setAllCaps(false); b.setTextSize(14); b.setTextColor(fgColor);
  b.setPadding(dp(3),0,dp(3),0);
  b.setMinimumHeight(0);
  GradientDrawable bg = new GradientDrawable(); bg.setColor(bgColor); bg.setCornerRadius(dp(13));
  b.setBackground(bg); return b;
 }
 @Override protected void onResume(){
  super.onResume(); resumed = true;
  if(isFinishing() || state != State.READY) return;
  if(!startedBubble){
   Bubble bubble = Bubble.instance;
   if(bubble == null || !bubble.localRecordingStarted(launchId)){discard(false);return;}
   startedBubble = true;
  }
  scheduleStart();
 }
 @Override public void onWindowFocusChanged(boolean focus){
  super.onWindowFocusChanged(focus);
  if(focus) scheduleStart();
  else if(state == State.RECORDING) discard(false);
 }
 private void scheduleStart(){
  if(startScheduled || !resumed || state != State.READY || isFinishing() || !hasWindowFocus() || stateText == null || waitingForMic) return;
  startScheduled = true;
  // Wait until the recording card has had a frame to become visible.
  stateText.postOnAnimation(() -> {
   startScheduled = false;
   if(!resumed || !hasWindowFocus() || state != State.READY || isFinishing()) return;
   if(!deviceReady()){discard(false);return;}
   if(checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED){
    waitingForMic = true;
    requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, ASK_MIC);
    return;
   }
   begin();
  });
 }
 @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] grants){
  super.onRequestPermissionsResult(request,permissions,grants);
  if(request != ASK_MIC) return;
  waitingForMic = false;
  if(grants.length == 0 || grants[0] != PackageManager.PERMISSION_GRANTED){
   fail("未允许麦克风，未录音"); return;
  }
  scheduleStart();
 }
 private boolean deviceReady() {
  PowerManager power = getSystemService(PowerManager.class);
  KeyguardManager keyguard = getSystemService(KeyguardManager.class);
  return power != null && power.isInteractive() && keyguard != null && !keyguard.isKeyguardLocked();
 }
 private void begin(){
  try{
   createdAt = System.currentTimeMillis();
   // A single cache file allows obvious cleanup after a process interruption.
   draft = new File(getCacheDir(),"local-recording.pending");
   Files.deleteIfExists(draft.toPath());
   if(getCacheDir().getUsableSpace() < 2L * 1024 * 1024) throw new IOException("Low disk");
   recorder = Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(this) : new MediaRecorder();
   recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
   recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
   recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
   recorder.setAudioChannels(1);
   recorder.setAudioSamplingRate(44100);
   recorder.setAudioEncodingBitRate(64000);
   recorder.setOutputFile(draft.getAbsolutePath());
   recorder.setOnErrorListener((r,w,e)->main.post(()->{ if(state == State.RECORDING && recorder == r) fail("录音中断，未保存"); }));
   recorder.prepare(); recorder.start();
   startedAt = SystemClock.elapsedRealtime();
   state = State.RECORDING;
   getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
   stateText.setText("● 正在本地录音");
   stateText.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
   stateText.setTextColor(RED);
   primary.setEnabled(true);
   main.post(tick);
  }catch(IOException | RuntimeException e){ fail("无法录音，请检查麦克风和手机剩余空间"); }
 }
 private void releaseRecorder(){
  MediaRecorder toRelease = recorder; recorder = null;
  if(toRelease != null) try{ toRelease.release(); }catch(RuntimeException ignored){}
  main.removeCallbacks(tick);
  if(getWindow() != null) getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
 }
 private boolean stopToReview(){
  if(state != State.RECORDING || recorder == null) return false;
  duration = SystemClock.elapsedRealtime() - startedAt;
  boolean okay = false;
  try{ recorder.stop(); okay = draft != null && draft.length() > 0; }
  catch(RuntimeException ignored){}
  finally{ releaseRecorder(); }
  if(!okay){fail("录音太短或未完成，未保存"); return false;}
  state = State.REVIEW;
  stateText.setText("录音已结束，是否保存？"); stateText.setTextColor(INK);
  timer.setText(formatDuration(duration));
  primary.setText("保存到手机"); secondary.setText("删除");
  return true;
 }
 private void cancelGesture(){
  if(state == State.DONE) return;
  if(state == State.RECORDING){
   if(SystemClock.elapsedRealtime() - startedAt < CONFIRM_DISCARD_MS){discard(false);return;}
   if(!stopToReview()) return;
  } else if(state == State.READY){discard(false);return;}
  if(confirm != null && confirm.isShowing()) return;
  confirm = new AlertDialog.Builder(this).setTitle("删除这段录音？")
   .setMessage("删除后不会保存。")
   .setNegativeButton("返回",null).setPositiveButton("删除",(d,w)->discard(false)).create();
  confirm.show();
 }
 private void saveDraft(){
  if(state != State.REVIEW || draft == null) return;
  File dir = new File(getFilesDir(),RECORDINGS_DIR);
  try{
   if(!dir.isDirectory()&&!dir.mkdirs()) throw new IOException("Could not create directory");
   SimpleDateFormat format = new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT);
   File output;
   long when = createdAt;
   do{ output = new File(dir,format.format(new Date(when++))+".m4a"); }while(output.exists());
   Files.move(draft.toPath(),output.toPath());
   draft = null; state = State.DONE;
   Toast.makeText(this,"已保存到豆豆语音「本地录音」",Toast.LENGTH_SHORT).show();
   finish();
  }catch(IOException | RuntimeException e){ Toast.makeText(this,"保存失败，录音还在，可重试或删除",Toast.LENGTH_SHORT).show(); }
 }
 private String formatDuration(long elapsed){
  long all = Math.max(0,elapsed)/1000;
  return String.format(Locale.ROOT,"%02d:%02d", all/60, all%60);
 }
 private void fail(String message){
  if(state == State.DONE) return;
  Toast.makeText(this,message,Toast.LENGTH_SHORT).show();
  discard(false);
 }
 private void discard(boolean destroyed){
  state = State.DONE;
  releaseRecorder();
  if(confirm != null && confirm.isShowing()) confirm.dismiss();
  if(draft != null){
   try{ Files.deleteIfExists(draft.toPath()); }catch(IOException | RuntimeException ignored){}
   draft = null;
  }
  if(!destroyed && !isFinishing()) finish();
 }
 @Override public void onBackPressed(){ cancelGesture(); }
 @Override protected void onPause(){
  resumed = false;
  if(!waitingForMic && state != State.DONE) discard(false);
  super.onPause();
 }
 @Override protected void onStop(){
  if(!waitingForMic && state != State.DONE) discard(false);
  super.onStop();
 }
 @Override protected void onDestroy(){
  main.removeCallbacksAndMessages(null);
  discard(true);
  if(Bubble.instance != null) Bubble.instance.localRecordingFinished(launchId);
  super.onDestroy();
 }
}
