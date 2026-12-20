package app.douvoice.ime;
import static app.douvoice.ime.VoiceJournal.Step.*;
import static app.douvoice.ime.VoiceJournal.Reason.*;
import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.InputMethod;
import android.app.KeyguardManager;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;

public final class Bubble extends AccessibilityService {
 static Bubble instance;
 final Handler h=new Handler(Looper.getMainLooper());
 final Runnable update=()->{queued=false;String before=this.state;refresh();if(!this.state.equals(before))Setup.statusChanged();};
 boolean queued,busy,captureReady,localRecording,localRecordingReady;int seq,localRecordId;long previewUntil;
 final BubbleGesture hold=new BubbleGesture();int holdWindow=-1;
 final ScreenTap screenTap=new ScreenTap();
 int screenId,screenWindow=-1;
 boolean screenReading;
 final Runnable delayedTap=()->{
  int window=screenTap.takeSingle();
  if(window>=0&&window==activeWindow()&&this.dot!=null&&screenAllowed(window))this.dot.performClick();
 };
 void cancelScreenTap(){h.removeCallbacks(delayedTap);screenTap.cancel();}
 boolean screenAllowed(int window){
  if(window<0||busy||localRecording||screenReading||!Setup.prefs(this).getBoolean("bubble",true)
   ||getSystemService(KeyguardManager.class).isKeyguardLocked())return false;
  AccessibilityNodeInfo n=focusedIn(window);EditorInfo e=editor();
  try{return !privateNode(n)&&(e==null||e.inputType==0||VoiceIme.accepts(e.inputType));}
  finally{release(n);}
 }
 final Runnable holdTimer=()->{if(hold.timer(SystemClock.uptimeMillis())==BubbleGesture.Outcome.RECORD)beginLocalRecording(true);};
 WindowManager wm;WindowManager.LayoutParams params;ImageButton dot;
 AccessibilityNodeInfo origin; String originalPackage;int originalWindow,originalField,selA,selB;long originalSession;boolean originalEmpty,originalTextEditor,focusRequested,focusAccepted;
 Hook hook;
 String retryText,retryPackage;long retryTask,retryUntil;
 String state="服务尚未连接";
 final SharedPreferences.OnSharedPreferenceChangeListener changes=(p,k)->{
  if("bubble".equals(k)&&!p.getBoolean(k,false)){cancel();cancelScreenTap();clearScreen();}
  if("bubble".equals(k)||"pin".equals(k)||"left".equals(k)||"horizontal".equals(k)||"glyph".equals(k)||"transparency".equals(k)||"height".equals(k)||(BubbleRules.DIAMETER_KEY.equals(k)||BubbleRules.LEGACY_SIZE_KEY.equals(k)))schedule();
 };
 class Hook extends InputMethod {
  int a=-1,b=-1,compA=-1,compB=-1;long session;
  Hook(){super(Bubble.this);}
  @Override public void onStartInput(EditorInfo e,boolean restarting){super.onStartInput(e,restarting);session++;a=e.initialSelStart;b=e.initialSelEnd;compA=compB=-1;schedule();}
  @Override public void onFinishInput(){super.onFinishInput();session++;a=b=compA=compB=-1;schedule();}
  @Override public void onUpdateSelection(int x,int y,int na,int nb,int ca,int cb){a=na;b=nb;compA=ca;compB=cb;}
 }
 @Override public InputMethod onCreateInputMethod(){hook=new Hook();return hook;}
 @Override protected void onServiceConnected(){
  instance=this;wm=getSystemService(WindowManager.class);state="无障碍已连接";Setup.prefs(this).registerOnSharedPreferenceChangeListener(changes);
  Setup.statusChanged();schedule();h.postDelayed(this::schedule,300);
 }
 @Override public void onAccessibilityEvent(AccessibilityEvent e){schedule();}
 void schedule(){if(!queued){queued=true;h.postDelayed(update,16);}}
 @Override public void onConfigurationChanged(android.content.res.Configuration c){super.onConfigurationChanged(c);schedule();}
 @Override public void onInterrupt(){cancel();clearScreen();hide();}
 @Override public void onDestroy(){Setup.prefs(this).unregisterOnSharedPreferenceChangeListener(changes);cancel();clearScreen();hide();h.removeCallbacksAndMessages(null);if(instance==this)instance=null;Setup.statusChanged();super.onDestroy();}
 void release(AccessibilityNodeInfo n){if(n!=null&&Build.VERSION.SDK_INT<33)n.recycle();}
 boolean privateNode(AccessibilityNodeInfo n){return n!=null&&(n.isPassword()||Build.VERSION.SDK_INT>=34&&n.isAccessibilityDataSensitive());}
 boolean editableNode(AccessibilityNodeInfo n){return n!=null&&n.isEditable()&&!privateNode(n)&&n.isEnabled()&&n.isVisibleToUser();}
 boolean textNode(AccessibilityNodeInfo n){return editableNode(n)&&n.isFocused();}
 EditorInfo editor(){return Build.VERSION.SDK_INT>=33&&hook!=null&&hook.getCurrentInputStarted()?hook.getCurrentInputEditorInfo():null;}
 java.util.List<AccessibilityWindowInfo> windows(){
  try{
   java.util.List<AccessibilityWindowInfo> list=getWindows();
   if(list!=null)return list;
  }catch(RuntimeException ignored){}
  return java.util.Collections.emptyList();
 }
 AccessibilityNodeInfo focused(){
  try{return findFocus(AccessibilityNodeInfo.FOCUS_INPUT);}catch(RuntimeException ignored){return null;}
 }
 AccessibilityNodeInfo focusedIn(int window){
  if(window<0)return null;
  AccessibilityNodeInfo n=focused();
  if(n!=null&&n.getWindowId()==window&&(textNode(n)||n.isPassword()))return n;
  release(n);
  // The accessibility overlay / keyboard can temporarily own the global focus.
  // Inspect the input focus only inside the one foreground application window.
  for(AccessibilityWindowInfo w:windows())if(w.getId()==window&&w.getType()==AccessibilityWindowInfo.TYPE_APPLICATION){
   AccessibilityNodeInfo root=null;
   try{root=w.getRoot();}catch(RuntimeException ignored){return null;}
   if(root==null)return null;
   try{return root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);}catch(RuntimeException ignored){return null;}finally{release(root);}
  }
  return null;
 }
 boolean supported(EditorInfo e, AccessibilityNodeInfo n){return e!=null&&VoiceIme.accepts(e.inputType)&&!privateNode(n);}
 int activeWindow(){
  int id=-1;
  for(AccessibilityWindowInfo w:windows())if(w.getType()==AccessibilityWindowInfo.TYPE_APPLICATION){
   if(w.isFocused())return w.getId();
   if(w.isActive())id=w.getId();
  }
  return id;
 }
 String nodePackage(AccessibilityNodeInfo n){return n==null||n.getPackageName()==null?null:n.getPackageName().toString();}
 boolean empty(AccessibilityNodeInfo n){return n!=null&&(n.isShowingHintText()||android.text.TextUtils.isEmpty(n.getText()));}
 boolean nodeAllowsEntry(AccessibilityNodeInfo n,boolean matchingTextEditor){
  return n!=null&&BubbleRules.customTextNode(textNode(n),matchingTextEditor,n.getInputType(),VoiceIme.accepts(n.getInputType()))&&
    n.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT);
 }
 boolean ownWindow(int id){
  if(id<0)return false;
  for(AccessibilityWindowInfo w:windows())if(w.getId()==id){
   AccessibilityNodeInfo root=null;
   try{root=w.getRoot();return getPackageName().equals(nodePackage(root));}
   catch(RuntimeException ignored){return false;}finally{release(root);}
  }
  return false;
 }
 int imeTop(int fallback){
  int width=getResources().getDisplayMetrics().widthPixels,limit=fallback;
  for(AccessibilityWindowInfo w:windows())if(w.getType()==AccessibilityWindowInfo.TYPE_INPUT_METHOD){
   Rect r=new Rect();w.getBoundsInScreen(r);
   limit=Math.min(limit,BubbleRules.keyboardTop(width,fallback,r.left,r.top,r.right,r.bottom,dp(110)));
  }
  return limit;
 }
 void preview(){previewUntil=SystemClock.uptimeMillis()+6500;schedule();h.postDelayed(this::schedule,6600);}
 void refresh(){
  if(wm==null)return;
  boolean preview=SystemClock.uptimeMillis()<previewUntil;
  SharedPreferences p=Setup.prefs(this);
  if((!p.getBoolean("bubble",true)&&!preview)||busy||localRecording||screenReading||ScreenTextBridge.previewing()||getSystemService(KeyguardManager.class).isKeyguardLocked()){state=localRecording?"正在本地录音":busy?"正在录音或整理":"悬浮球已关闭或屏幕锁定";hide();return;}
  if(Build.VERSION.SDK_INT<33&&!preview){state="悬浮球需要 Android 13 或以上";hide();return;}
  EditorInfo info=editor();AccessibilityNodeInfo n=focused();
  boolean secure=privateNode(n)||(info!=null&&!VoiceIme.accepts(info.inputType)&&info.inputType!=0);
  boolean show=BubbleRules.show(preview,secure,p.getBoolean("pin",true),supported(info,n),textNode(n));release(n);
  if(!show){state=secure?"敏感或非文字输入框已隐藏":"已连接 · 等待文字输入框";hide();return;}
  int side=Gravity.LEFT;
  android.util.DisplayMetrics d=getResources().getDisplayMetrics();

  int size=ballSize(p);
  int bottom=BubbleRules.bottom(d.heightPixels,imeTop(d.heightPixels),size,dp(8),dp(46));
  int y=BubbleRules.clamp(Math.round(d.heightPixels*p.getFloat("height",.68f)),dp(48),bottom);
  if(dragging||hold.pending())return;
  int x=BubbleRules.position(p.getFloat("horizontal",p.getBoolean("left",false)?0f:1f),d.widthPixels,size,dp(8));
  if(dot!=null){
   dot.setImageResource(Setup.glyph(p));if(!dot.isPressed())dot.setAlpha(BubbleRules.alpha(p.getInt("transparency",45)));
   if(params.x!=x||params.y!=y||params.width!=size||params.height!=size||params.gravity!=(Gravity.TOP|side)){params.x=x;params.y=y;params.width=size;params.height=size;params.gravity=Gravity.TOP|side;try{wm.updateViewLayout(dot,params);}catch(RuntimeException ex){hide();state="系统拒绝调整悬浮球位置";return;}}
   state="悬浮球已显示";return;
  }
  ImageButton v=new ImageButton(this){
   final Paint ring=new Paint(Paint.ANTI_ALIAS_FLAG);
   @Override protected void onDraw(Canvas canvas){
    super.onDraw(canvas);
    if(!hold.pending())return;
    final float inset=dp(5);
    final float angle=360*hold.fraction(SystemClock.uptimeMillis());
    ring.setStyle(Paint.Style.STROKE);ring.setStrokeWidth(dp(6));ring.setStrokeCap(Paint.Cap.ROUND);
    ring.setColor(0xD3222C32);canvas.drawOval(inset,inset,getWidth()-inset,getHeight()-inset,ring);
    ring.setStrokeWidth(dp(4));
    ring.setColor(0xFFFF5264);
    if(angle>0)canvas.drawArc(inset,inset,getWidth()-inset,getHeight()-inset,-90,angle,false,ring);
    postInvalidateOnAnimation();
   }
  };v.setImageResource(Setup.glyph(p));v.setAlpha(BubbleRules.alpha(p.getInt("transparency",45)));v.setScaleType(ImageView.ScaleType.FIT_CENTER);v.setPadding(0,0,0,0);
  v.setBackgroundColor(Color.TRANSPARENT);v.setContentDescription(ScreenTextBridge.available()?"单击听写，快速双击截屏取字，按住三秒本地录音":"单击听写，按住三秒本地录音");v.setOnClickListener(w->begin());
  v.setOnLongClickListener(w->{beginLocalRecording(false);return true;});v.setOnTouchListener(new Drag());
  WindowManager.LayoutParams a=new WindowManager.LayoutParams(size,size,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);
  a.gravity=Gravity.TOP|side;a.x=x;a.y=y;
  try{wm.addView(v,a);dot=v;params=a;state="悬浮球已显示";
   if(!preview&&!p.getBoolean("recordingGestureExplained",false)){
    p.edit().putBoolean("recordingGestureExplained",true).apply();
    toast("单击听写，长按 3 秒本地录音");
   }
  }catch(RuntimeException e){state="系统未允许绘制悬浮球 · "+e.getClass().getSimpleName();}
 }
 int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}
 int ballSize(SharedPreferences p){return dp(Setup.bubbleDiameter(p));}
 boolean dragging;
 class Drag implements View.OnTouchListener {
  float x,y;int start,startX,slop,size;boolean multiTouch,secondTap;
  public boolean onTouch(View v,MotionEvent e){
   if(v!=dot||params==null)return false;
   SharedPreferences p=Setup.prefs(Bubble.this);
   switch(e.getActionMasked()){
    case MotionEvent.ACTION_DOWN:
     cancelHold();multiTouch=false;
     holdWindow=activeWindow();
     secondTap=ScreenTextBridge.available()&&screenTap.takeSecond(e.getDownTime(),holdWindow);
     h.removeCallbacks(delayedTap);
     hold.start(e.getDownTime());h.postAtTime(holdTimer,hold.deadline());v.invalidate();
     x=e.getRawX();y=e.getRawY();start=params.y;startX=params.x;
     size=params.width;
     slop=BubbleRules.threshold(p.getInt("touch",1),ViewConfiguration.get(Bubble.this).getScaledTouchSlop())+Math.max(0,(size-dp(54))/4);
     v.setPressed(true);v.setAlpha(1f);return true;
    case MotionEvent.ACTION_POINTER_DOWN:
     multiTouch=true;cancelHold();dragging=false;v.setPressed(false);return true;
    case MotionEvent.ACTION_MOVE:
     if(multiTouch)return true;
     if(!dragging&&Math.hypot(e.getRawX()-x,e.getRawY()-y)<=slop)return true;
     cancelHold();dragging=true;
     android.util.DisplayMetrics d=getResources().getDisplayMetrics();
     params.x=BubbleRules.clamp(startX+Math.round(e.getRawX()-x),dp(8),BubbleRules.edge(d.widthPixels,size,dp(8)));
     params.y=BubbleRules.clamp(start+Math.round(e.getRawY()-y),dp(48),BubbleRules.bottom(d.heightPixels,imeTop(d.heightPixels),size,dp(8),dp(46)));
     try{wm.updateViewLayout(dot,params);}catch(RuntimeException ex){hide();}
     return true;
    case MotionEvent.ACTION_UP:
     v.setPressed(false);v.setAlpha(BubbleRules.alpha(p.getInt("transparency",45)));
     h.removeCallbacks(holdTimer);
     BubbleGesture.Outcome action=hold.release(e.getEventTime(),!dragging&&!multiTouch&&Math.hypot(e.getRawX()-x,e.getRawY()-y)<=slop);
     v.invalidate();
     if(!dragging){
      if(action==BubbleGesture.Outcome.RECORD)beginLocalRecording(true);
      else if(action==BubbleGesture.Outcome.TAP){
       int window=activeWindow();
       if(!ScreenTextBridge.available()||window<0||SystemClock.uptimeMillis()<previewUntil)v.performClick();
       else if(holdWindow==window&&secondTap){
        if(ScreenTap.quick(e.getDownTime(),e.getEventTime()))beginScreenRead(window);
       }else if(holdWindow==window){
        screenTap.start(e.getEventTime(),window);
        h.postAtTime(delayedTap,e.getEventTime()+ScreenTap.GAP);
       }
      }
      schedule();
      return true;
     }
     dragging=false;
     float horizontal=BubbleRules.positionFraction(params.x,getResources().getDisplayMetrics().widthPixels,params.width,dp(8));
     p.edit().putFloat("horizontal",horizontal).putBoolean("left",horizontal<.5f).putFloat("height",(float)params.y/getResources().getDisplayMetrics().heightPixels).apply();
     schedule();return true;
    case MotionEvent.ACTION_CANCEL:
     cancelHold();v.setPressed(false);v.setAlpha(BubbleRules.alpha(p.getInt("transparency",45)));dragging=false;schedule();return true;
   }
   return true;
  }
 }
 void cancelHold(){h.removeCallbacks(holdTimer);hold.cancel();if(dot!=null)dot.invalidate();}
 void hide(){cancelScreenTap();cancelHold();dragging=false;if(dot!=null){try{wm.removeViewImmediate(dot);}catch(RuntimeException ignored){}dot=null;params=null;}}
 void clearScreen(){screenId++;screenReading=false;screenWindow=-1;}
 boolean acceptsScreen(int id,int window){
  return screenReading&&id==screenId&&screenWindow==window&&activeWindow()==window
   &&Setup.prefs(this).getBoolean("bubble",true)&&!getSystemService(KeyguardManager.class).isKeyguardLocked();
 }
 void finishScreen(int id,String result,String error){
  if(!screenReading||id!=screenId)return;
  boolean current=acceptsScreen(id,screenWindow);
  clearScreen();
  if(current&&result!=null&&!result.isBlank()){
   try{ScreenTextBridge.open(this,result);}
   catch(RuntimeException ignored){toast("无法打开取字结果，请重试");}
  }else if(current){toast(error==null?"没有识别到文字":error);}
  schedule();
 }
 void beginScreenRead(int window){
  if(!ScreenTextBridge.available()||!screenAllowed(window)||activeWindow()!=window||ownWindow(window))return;
  int id=++screenId;screenWindow=window;screenReading=true;hide();
  h.postDelayed(()->finishScreen(id,null,"截屏取字超时，请重试"),8000);
  try{
   takeScreenshotOfWindow(window,getMainExecutor(),new TakeScreenshotCallback(){
    @Override public void onSuccess(ScreenshotResult result){
     if(!acceptsScreen(id,window)){result.getHardwareBuffer().close();finishScreen(id,null,null);return;}
     ScreenTextBridge.recognize(Bubble.this,result,(text,error)->finishScreen(id,text,error));
    }
    @Override public void onFailure(int code){
     finishScreen(id,null,code==ERROR_TAKE_SCREENSHOT_SECURE_WINDOW?"这个页面禁止截屏":"无法截取当前窗口，请重试");
    }
   });
  }catch(RuntimeException ignored){finishScreen(id,null,"截屏不可用，请检查豆豆语音的无障碍服务");}
 }
 boolean localRecordingStarted(int id){
  if(!localRecording||id!=localRecordId||!Setup.prefs(this).getBoolean("bubble",true))return false;
  localRecordingReady=true;return true;
 }
 void localRecordingFinished(int id){
  if(id!=localRecordId)return;
  localRecording=false;localRecordingReady=false;schedule();
 }
 void beginLocalRecording(boolean fromTouch){
  if(localRecording||busy||screenReading||ScreenTextBridge.previewing()||dot==null||!Setup.prefs(this).getBoolean("bubble",true))return;
  dot.setPressed(false);dot.setAlpha(BubbleRules.alpha(Setup.prefs(this).getInt("transparency",45)));
  if(SystemClock.uptimeMillis()<previewUntil){toast("长按 3 秒录音。试用预览不会开启麦克风。");return;}
  int window=activeWindow();
  if(fromTouch&&holdWindow!=window)return;
  AccessibilityNodeInfo n=focusedIn(window);EditorInfo e=editor();
  boolean sensitive=privateNode(n)||(e!=null&&e.inputType!=0&&!VoiceIme.accepts(e.inputType));
  release(n);
  if(sensitive||getSystemService(KeyguardManager.class).isKeyguardLocked())return;
  if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
   toast("请先在豆豆语音的权限管理中授权麦克风");return;
  }
  int x=params.x,y=params.y,diameter=params.width;localRecording=true;localRecordingReady=false;hide();
  int request=++localRecordId;
  h.postDelayed(()->{if(localRecording&&localRecordId==request&&!localRecordingReady){localRecordingFinished(request);toast("录音卡未打开，请重试");}},3000);
  try{
   startActivity(new Intent(this,LocalRecordActivity.class).putExtra("recordLaunchId",request).putExtra("bubbleSize",diameter).putExtra("x",x).putExtra("y",y)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_MULTIPLE_TASK));
  }catch(RuntimeException ex){localRecordingFinished(request);toast("系统不允许打开录音卡");}
 }
 void begin(){
  if(localRecording||busy||screenReading||ScreenTextBridge.previewing())return;
  if(SystemClock.uptimeMillis()<previewUntil){toast("悬浮球显示正常。到备忘录点输入框后再录音。");return;}
  int window=activeWindow();
  AccessibilityNodeInfo n=focusedIn(window);EditorInfo e=editor();
  if(retryText!=null&&SystemClock.uptimeMillis()<retryUntil&&retryText==BubbleCapture.recovery){
   if(retryPackage!=null&&((e!=null&&retryPackage.equals(e.packageName))||retryPackage.equals(nodePackage(n)))){
    retryCurrent(n,e,window);release(n);return;
   }
   clearRetry();
  }
  if(getSystemService(KeyguardManager.class).isKeyguardLocked()||privateNode(n)||
     (e!=null&&e.inputType!=0&&!VoiceIme.accepts(e.inputType))){release(n);hide();return;}
  boolean hasNode=textNode(n)&&n.getWindowId()==window;
  boolean target=supported(e,n)&&hook.getCurrentInputConnection()!=null&&window>=0&&hook.compA<0&&
    (!hasNode||e.packageName!=null&&e.packageName.equals(nodePackage(n)));
  originalTextEditor=hasNode&&supported(e,n)&&e.packageName!=null&&e.packageName.equals(nodePackage(n));
  boolean nativeTarget=hasNode&&nodeAllowsEntry(n,originalTextEditor)&&empty(n);
  originalEmpty=hasNode&&empty(n);
  if(hasNode&&(target||nativeTarget)){origin=n;}else{release(n);origin=null;}
  originalPackage=target?e.packageName:nativeTarget?nodePackage(origin):null;
  originalWindow=window;originalField=target?e.fieldId:-1;
  originalSession=target?hook.session:-1;selA=target?hook.a:-1;selB=target?hook.b:-1;
  focusRequested=false;focusAccepted=false;
  long task=VoiceJournal.task(),startedAt=RunTiming.now();int token=++seq;busy=true;captureReady=false;
  h.postDelayed(()->{if(matches(token)&&!captureReady){VoiceJournal.add(this,task,true,CAPTURE,CARD_NOT_OPEN,0);new RunTiming(this,task,true,startedAt).finish(CARD_NOT_OPEN);cancel();schedule();toast("录音卡片未打开，请再点一下");}},2200);
  int y=params==null?dp(150):params.y,x=params==null?dp(10):params.x,diameter=params==null?dp(54):params.width;hide();
  try{startActivity(new Intent(this,BubbleCapture.class).putExtra("task",task).putExtra("startedAt",startedAt).putExtra("token",token).putExtra("bubbleSize",diameter).putExtra("y",y)
    .putExtra("x",x).putExtra("style",PolishPlan.style(originalPackage,target&&(e.imeOptions&EditorInfo.IME_MASK_ACTION)==EditorInfo.IME_ACTION_SEARCH)).putExtra("search",target&&(e.imeOptions&EditorInfo.IME_MASK_ACTION)==EditorInfo.IME_ACTION_SEARCH).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_MULTIPLE_TASK));}
  catch(RuntimeException ex){VoiceJournal.add(this,task,true,CAPTURE,CARD_NOT_OPEN,0);new RunTiming(this,task,true,startedAt).finish(CARD_NOT_OPEN);cancel();schedule();toast("系统不允许打开录音卡片");}
 }
 void captureStarted(int token){if(matches(token))captureReady=true;}
 boolean matches(int token){return busy&&seq==token&&Setup.prefs(this).getBoolean("bubble",true);}
 void cancel(){++seq;busy=false;release(origin);origin=null;originalPackage=null;}
 void aborted(int token){if(matches(token)){cancel();schedule();}}
 void deliver(int token,String value,long task,RunTiming timing){timing.insert=RunTiming.now();if(matches(token))h.postDelayed(()->insert(token,value,0,task,timing),40);else finishInsert(timing,TARGET_CHANGED,0);}
 void finishInsert(RunTiming timing,VoiceJournal.Reason reason,int code){timing.stage(INSERT,reason,code,timing.insert);timing.finish(reason);}
 void insert(int token,String value,int attempt,long task,RunTiming timing){
  if(!matches(token)){finishInsert(timing,TARGET_CHANGED,0);return;}
  if(getSystemService(KeyguardManager.class).isKeyguardLocked()){finishInsert(timing,TARGET_CHANGED,0);cancel();schedule();return;}
  EditorInfo e=editor();
  int foreground=activeWindow();
  boolean sameWindow=foreground>=0&&foreground==originalWindow;
  boolean card=!sameWindow&&ownWindow(foreground);
  if(originalPackage!=null&&BubbleRules.waitForWindow(originalWindow,foreground,card,attempt)){
   h.postDelayed(()->insert(token,value,attempt+1,task,timing),100);
   return;
  }
  AccessibilityNodeInfo n=sameWindow?focusedIn(foreground):null;
  // A global focus lookup can lag the original view after closing the recording card.
  if(n==null&&sameWindow&&origin!=null){
   try{if(origin.refresh()&&textNode(origin)&&origin.getWindowId()==foreground)
    n=AccessibilityNodeInfo.obtain(origin);}catch(RuntimeException ignored){}
  }
  boolean sameNode=textNode(n)&&origin!=null&&origin.equals(n)&&n.getWindowId()==originalWindow&&
     originalPackage!=null&&originalPackage.equals(nodePackage(n));
  boolean otherEditor=n!=null&&n.isFocused()&&n.isEditable()&&!sameNode&&origin!=null;
  if(attempt>=3&&attempt<15&&BubbleRules.canRefocus(e==null,sameWindow,origin!=null,otherEditor||privateNode(n),originalEmpty,focusRequested)){
   focusRequested=true;
   try {
    // Never search for an alternate editor or simulate a tap. Ask Android to
    // restore input focus only on the very same recorded node, if still empty.
    if(origin.refresh()&&editableNode(origin)&&origin.isFocusable()&&origin.getWindowId()==foreground&&
      originalPackage!=null&&originalPackage.equals(nodePackage(origin))&&
      (VoiceIme.accepts(origin.getInputType())||origin.getInputType()==0&&originalTextEditor)&&empty(origin)&&
      BubbleRules.noNewSelection(selA,selB,origin.getTextSelectionStart(),origin.getTextSelectionEnd())&&
      origin.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_FOCUS)){
     focusAccepted=origin.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_FOCUS.getId());
     if(focusAccepted){
      release(n);
      h.postDelayed(()->insert(token,value,attempt+1,task,timing),150);
      return;
     }
    }
   }catch(RuntimeException ignored){}
  }
  boolean sameEditor=e!=null&&hook!=null&&originalSession>=0&&!otherEditor&&
    BubbleRules.target(supported(e,n),sameWindow,originalPackage,e.packageName,originalField,e.fieldId,
    origin!=null,sameNode,hook.session==originalSession,selA,selB,hook.a,hook.b,hook.compA);
  boolean knownEditor=originalTextEditor&&(e==null||supported(e,n)&&originalPackage!=null&&originalPackage.equals(e.packageName));
  boolean allowedEditor=e==null||supported(e,n)&&originalPackage!=null&&originalPackage.equals(e.packageName);
  boolean action=sameNode&&nodeAllowsEntry(n,knownEditor);
  boolean canSet=BubbleRules.emptyFieldFallback(sameNode,sameWindow,allowedEditor,action,
     originalEmpty,sameNode&&empty(n)&&BubbleRules.noNewSelection(selA,selB,n.getTextSelectionStart(),n.getTextSelectionEnd())&&
     (hook==null||BubbleRules.noNewSelection(selA,selB,hook.a,hook.b)),hook!=null&&hook.compA>=0);
  // Only replace a freshly rechecked, still empty, original field.
  boolean sent=false,dispatched=false;
  if(canSet){
   try{
    boolean fresh=n.refresh()&&empty(n)&&nodeAllowsEntry(n,knownEditor)&&
      BubbleRules.noNewSelection(selA,selB,n.getTextSelectionStart(),n.getTextSelectionEnd());
    canSet=BubbleRules.directEntry(canSet,fresh,n.isFocused(),originalPackage.equals(nodePackage(n))&&
       n.getWindowId()==originalWindow&&activeWindow()==originalWindow);
   }catch(RuntimeException ex){canSet=false;}
   if(!canSet){release(n);n=null;sameEditor=false;}
  }
  InputMethod.AccessibilityInputConnection preferredConnection=null;
  if(BubbleRules.prioritizeLongWeChatIme(originalPackage,value,sameEditor,hook!=null&&hook.session==originalSession,canSet,true)){
   preferredConnection=hook.getCurrentInputConnection();
  }
  if(preferredConnection!=null){
   // Once requested, do not try a second write even if commitText throws.
   dispatched=true;
   try{preferredConnection.commitText(value,1,null);sent=true;}catch(RuntimeException ignored){}
  }
  if(!sent&&!dispatched&&canSet){
   Bundle args=new Bundle();args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value);
   try{sent=n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args);}
   catch(RuntimeException ex){dispatched=true;}
  }
  if(!sent&&!dispatched&&sameEditor&&hook.getCurrentInputConnection()!=null){
   dispatched=true;
   try{hook.getCurrentInputConnection().commitText(value,1,null);sent=true;}catch(RuntimeException ignored){}
  }
  if(!sent&&!dispatched&&originalPackage!=null&&attempt<15){
   release(n);h.postDelayed(()->insert(token,value,attempt+1,task,timing),100);return;
  }
  if(sent){
   if(originalEmpty&&sameNode&&n!=null)verifyInsert(AccessibilityNodeInfo.obtain(n),value,originalPackage,originalWindow,dispatched,timing);
   else finishInsert(timing,WRITE_REQUESTED,0);
  }
  release(n);
  if(!sent)finishInsert(timing,originalPackage==null?TARGET_UNAVAILABLE:!sameWindow&&(foreground<0||card)?WINDOW_PENDING:dispatched||canSet?INPUT_REJECTED:TARGET_CHANGED,
    originalPackage==null?0:!sameWindow?(foreground<0?11:card?12:1):e==null?(origin==null?6:focusAccepted?7:focusRequested?8:2):!supported(e,n)?3:4);
  String pkg=originalPackage;
  cancel();schedule();
  if(!sent){
   BubbleCapture.stash(value);
   if(pkg!=null&&!dispatched){
    retryText=value;retryPackage=pkg;retryTask=task;retryUntil=SystemClock.uptimeMillis()+120000;
    h.postDelayed(()->{if(retryText==value&&SystemClock.uptimeMillis()>=retryUntil)clearRetry();},120000);
    toast("未填入。请点回原输入框，再点悬浮球填入");
   }else toast("未填入，草稿已暂存 2 分钟，可在豆豆语音复制");
  }
 }
 void verifyInsert(AccessibilityNodeInfo field,String value,String pkg,int window,boolean viaIme,RunTiming timing){
  final int generation=seq+1; // cancel() releases this capture immediately after scheduling.
  h.postDelayed(()->{
   boolean confirmed=false,blank=false;
   try{
    boolean fresh=!getSystemService(KeyguardManager.class).isKeyguardLocked()&&activeWindow()==window&&field.refresh();
    boolean same=fresh&&editableNode(field)&&field.getWindowId()==window&&pkg.equals(nodePackage(field));
    if(same){
     confirmed=BubbleRules.confirmedEmptyInsert(fresh,same,field.isShowingHintText(),field.getText(),value);
     blank=textNode(field)&&empty(field);
    }
   }catch(RuntimeException ignored){}finally{release(field);}
   finishInsert(timing,confirmed?WRITE_CONFIRMED:blank?WRITE_EMPTY:WRITE_REQUESTED,viaIme?10:9);
   if(blank&&!busy&&instance==this&&seq==generation){
    BubbleCapture.stash(value);
    toast("输入框仍为空，草稿已暂存，可在豆豆语音复制");
   }
  },450);
 }
 void clearRetry(){retryText=null;retryPackage=null;retryTask=0;retryUntil=0;}
 void retryCurrent(AccessibilityNodeInfo n,EditorInfo e,int window){
  if(getSystemService(KeyguardManager.class).isKeyguardLocked()||privateNode(n)){
   clearRetry();return;
  }
  boolean editorMatches=e!=null&&retryPackage.equals(e.packageName)&&supported(e,n);
  boolean knownNode=textNode(n)&&n.getWindowId()==window&&retryPackage.equals(nodePackage(n));
  boolean nodeBlocked=n!=null&&textNode(n)&&!knownNode;
  boolean canCommit=editorMatches&&!nodeBlocked&&hook!=null&&hook.compA<0&&hook.getCurrentInputConnection()!=null;
  boolean canSet=knownNode&&empty(n)&&(e==null||editorMatches)&&nodeAllowsEntry(n,editorMatches)&&(hook==null||hook.compA<0);
  if(!BubbleRules.retryAtFocusedEditor(window>=0,editorMatches,canCommit,canSet)){
   VoiceJournal.add(this,retryTask,true,INSERT,TARGET_UNAVAILABLE,5);toast("请先点聊天输入框，再点悬浮球");return;
  }
  String value=retryText;long task=retryTask;clearRetry();boolean dispatched=false;
  try{
   if(canCommit){hook.getCurrentInputConnection().commitText(value,1,null);dispatched=true;}
   else{Bundle args=new Bundle();args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value);
    dispatched=n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT.getId(),args);}
  }catch(RuntimeException ignored){}
  if(dispatched){if(BubbleCapture.recovery==value){BubbleCapture.recovery=null;Setup.statusChanged();}}
  else{VoiceJournal.add(this,task,true,INSERT,INPUT_REJECTED,5);toast("应用未接收，草稿已暂存，可在豆豆语音复制");}
 }
 void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
}
