package app.douvoice.ime;

import android.accessibilityservice.AccessibilityService;
import android.app.Activity;
import android.app.KeyguardManager;
import android.content.*;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.os.*;
import android.view.WindowManager;
import android.widget.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;

public final class ScreenTextActivity extends Activity {
 interface Result {void finish(String value,String error);}
 private static String pending;
 private static int sequence;
 static boolean previewing;
 private int request;
 private TextView preview;

 static void open(Context c,String value){
  pending=value;
  int id=++sequence;
  previewing=true;
  new Handler(Looper.getMainLooper()).postDelayed(()->{
   if(sequence==id&&pending!=null)clear(id);
  },2500);
  try{c.startActivity(new Intent(c,ScreenTextActivity.class).putExtra("request",id)
   .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_MULTIPLE_TASK));}
  catch(RuntimeException ex){clear(id);throw ex;}
 }
 static void clear(int id){
  if(id!=sequence)return;
  pending=null;previewing=false;
  if(Bubble.instance!=null)Bubble.instance.schedule();
 }
 static void recognize(Context context,AccessibilityService.ScreenshotResult shot,Result callback){
  Bitmap pixels=null;
  try(HardwareBuffer hb=shot.getHardwareBuffer()){
   Bitmap hardware=Bitmap.wrapHardwareBuffer(hb,shot.getColorSpace());
   if(hardware==null){callback.finish(null,"无法读取截图");return;}
   try{pixels=hardware.copy(Bitmap.Config.ARGB_8888,false);}
   finally{hardware.recycle();}
  }catch(RuntimeException ex){callback.finish(null,"无法读取截图");return;}
  if(pixels==null){callback.finish(null,"无法读取截图");return;}
  final Bitmap frame=pixels;
  TextRecognizer client=null;
  try{
   client=TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
   final TextRecognizer recognizer=client;
   recognizer.process(InputImage.fromBitmap(frame,0)).addOnCompleteListener(context.getMainExecutor(),task->{
    try{
     if(task.isSuccessful()&&task.getResult()!=null)callback.finish(task.getResult().getText(),null);
     else callback.finish(null,"本地文字识别失败，请重试");
    }finally{recognizer.close();frame.recycle();}
   });
  }catch(RuntimeException ex){
   if(client!=null)client.close();
   frame.recycle();
   callback.finish(null,"无法启动本地文字识别");
  }
 }
 private boolean locked(){return getSystemService(KeyguardManager.class).isKeyguardLocked();}
 private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 @Override public void onCreate(Bundle state){
  super.onCreate(state);
  getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  setFinishOnTouchOutside(false);
  request=getIntent().getIntExtra("request",-1);
  if(request!=sequence||pending==null||locked()){finish();return;}
  String value=pending;pending=null;
  LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
  body.setPadding(dp(20),dp(24),dp(20),dp(16));
  body.setOnApplyWindowInsetsListener((view,insets)->{
   android.graphics.Insets safe=insets.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout());
   view.setPadding(dp(20)+safe.left,dp(24)+safe.top,dp(20)+safe.right,dp(16)+safe.bottom);
   return insets;
  });
  setContentView(body);
  TextView title=new TextView(this);title.setText("截屏取字");title.setTextSize(22);body.addView(title);
  TextView hint=new TextView(this);hint.setText("已在手机上识别，可长按选中文字。");body.addView(hint);
  ScrollView scroll=new ScrollView(this);
  body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1f));
  preview=new TextView(this);preview.setTextSize(16);preview.setPadding(0,dp(12),0,dp(12));preview.setTextIsSelectable(true);
  preview.setText(value);
  preview.setCustomSelectionActionModeCallback(new android.view.ActionMode.Callback(){
   @Override public boolean onCreateActionMode(android.view.ActionMode mode,android.view.Menu menu){return true;}
   @Override public boolean onPrepareActionMode(android.view.ActionMode mode,android.view.Menu menu){
    for(int i=menu.size()-1;i>=0;i--){int item=menu.getItem(i).getItemId();if(item!=android.R.id.copy&&item!=android.R.id.selectAll)menu.removeItem(item);}
    return true;
   }
   @Override public boolean onActionItemClicked(android.view.ActionMode mode,android.view.MenuItem item){
    if(item.getItemId()!=android.R.id.copy)return false;
    int a=preview.getSelectionStart(),b=preview.getSelectionEnd();
    if(a>=0&&b>=0&&a!=b)copy(preview.getText().subSequence(Math.min(a,b),Math.max(a,b)));
    mode.finish();return true;
   }
   @Override public void onDestroyActionMode(android.view.ActionMode mode){}
  });
  scroll.addView(preview);
  Button copy=new Button(this);copy.setText("复制全文");body.addView(copy);copy.setOnClickListener(v->copy(preview.getText()));
  Button close=new Button(this);close.setText("关闭");body.addView(close);close.setOnClickListener(v->finish());
 }
 private void copy(CharSequence text){
  if(locked()||text.length()==0)return;
  ClipData clip=ClipData.newPlainText("截屏文字",text);
  PersistableBundle extras=new PersistableBundle();
  extras.putBoolean("android.content.extra.IS_SENSITIVE",true);clip.getDescription().setExtras(extras);
  getSystemService(ClipboardManager.class).setPrimaryClip(clip);
  Toast.makeText(this,"文字已复制",Toast.LENGTH_SHORT).show();
 }
 @Override protected void onStop(){if(preview!=null)preview.setText("");clear(request);finish();super.onStop();}
 @Override protected void onDestroy(){clear(request);super.onDestroy();}
}
