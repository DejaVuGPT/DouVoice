package app.douvoice.ime;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Comparator;
import java.util.regex.Pattern;

/** Explicitly saved local recordings. No microphone, network, or background playback. */
public final class LocalRecordLibrary extends Activity {
 private static final int EXPORT=73;
 private static final Pattern NAME=Pattern.compile("[0-9]{8}-[0-9]{6}-[0-9]{3}\\.m4a");
 private static final int INK=0xFF102F37, MUTED=0xFF526970, GREEN=0xFF116A5D;
 private File[] files=new File[0];
 private MediaPlayer player;
 private String current,pendingExport;
 private boolean preparing,exporting;
 private BaseAdapter adapter;
 private TextView notice;

 private int dp(int value){return Math.round(getResources().getDisplayMetrics().density*value);}
 private File folder(){return new File(getFilesDir(),"recordings");}
 static boolean savedName(String name){return name!=null&&NAME.matcher(name).matches();}
 static String title(String name){
  return name.substring(0,4)+"-"+name.substring(4,6)+"-"+name.substring(6,8)+"  "+
   name.substring(9,11)+":"+name.substring(11,13)+":"+name.substring(13,15);
 }
 static boolean savedFile(File f){return savedName(f.getName())&&f.isFile()&&!Files.isSymbolicLink(f.toPath());}
 private File resolve(String name){
  if(!savedName(name))return null;
  File f=new File(folder(),name);
  return savedFile(f)?f:null;
 }
 private LinearLayout vertical(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;}
 private TextView text(String label,int size,int color){
  TextView t=new TextView(this);t.setText(label);t.setTextSize(size);t.setTextColor(color);
  t.setLineSpacing(dp(2),1f);return t;
 }
 private Button button(String label,Runnable action){
  Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextColor(GREEN);
  b.setTextSize(14);b.setMinHeight(dp(48));b.setOnClickListener(v->action.run());return b;
 }
 @Override public void onCreate(Bundle state){
  super.onCreate(state);
  if(state!=null)pendingExport=state.getString("pendingExport");
  LinearLayout root=vertical();root.setBackgroundColor(0xFFF2F5F6);root.setPadding(dp(16),dp(8),dp(16),dp(8));
  root.setOnApplyWindowInsetsListener((v,insets)->{
   if(Build.VERSION.SDK_INT>=30){
    android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
    v.setPadding(dp(16)+bars.left,dp(8)+bars.top,dp(16)+bars.right,dp(8)+bars.bottom);
   }
   return insets;
  });
  if(Build.VERSION.SDK_INT<30)root.setFitsSystemWindows(true);
  Button back=button("返回",this::finish);root.addView(back,new LinearLayout.LayoutParams(-2,-2));
  TextView heading=text("本地录音",25,INK);heading.setTypeface(null,Typeface.BOLD);
  heading.setAccessibilityHeading(true);root.addView(heading);
  TextView desc=text("只显示已保存的录音，不会自动上传或转写。",14,MUTED);
  desc.setPadding(0,dp(4),0,dp(8));root.addView(desc);
  notice=text("",14,MUTED);notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
  notice.setPadding(0,dp(3),0,dp(7));root.addView(notice);
  ListView list=new ListView(this);
  list.setDivider(null);list.setDividerHeight(dp(8));
  list.setItemsCanFocus(true);
  root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
  adapter=new BaseAdapter(){
   @Override public int getCount(){return files.length;}
   @Override public Object getItem(int position){return files[position];}
   @Override public long getItemId(int position){return position;}
   @Override public View getView(int p,View old,ViewGroup parent){return row(files[p]);}
  };
  list.setAdapter(adapter);setContentView(root);root.requestApplyInsets();
 }
 @Override protected void onResume(){super.onResume();reload();}
 private void reload(){
  File[] list=folder().listFiles(LocalRecordLibrary::savedFile);
  files=list==null?new File[0]:list;
  Arrays.sort(files,Comparator.comparing(File::getName).reversed());
  notice.setText(files.length==0?"还没有录音。长按悬浮球 3 秒录音，结束后点「保存到手机」。":files.length+" 条录音 · 可导出音频到系统文件");
  adapter.notifyDataSetChanged();
 }
 private View row(File f){
  String name=f.getName(),when=title(name);
  LinearLayout card=vertical();
  GradientDrawable bg=new GradientDrawable();bg.setColor(0xFFFFFFFF);bg.setCornerRadius(dp(16));card.setBackground(bg);
  card.setPadding(dp(12),dp(9),dp(12),dp(3));
  TextView heading=text(when,17,INK);heading.setTypeface(null,Typeface.BOLD);card.addView(heading);
  LinearLayout actions=new LinearLayout(this);actions.setGravity(Gravity.CENTER_VERTICAL);card.addView(actions);
  boolean active=name.equals(current);
  String playback=active?(preparing?"取消播放":"停止"):"播放";
  addAction(actions,playback,when,()->{if(name.equals(current))stopPlayback();else play(name);});
  addAction(actions,"导出",when,()->export(name));
  addAction(actions,"删除",when,()->confirmDelete(name));
  return card;
 }
 private void addAction(LinearLayout row,String title,String time,Runnable action){
  Button b=button(title,action);b.setContentDescription(title+"，"+time+" 的录音");
  row.addView(b,new LinearLayout.LayoutParams(0,-2,1));
 }
 private void play(String name){
  File f=resolve(name);
  if(f==null){toast("找不到该录音");reload();return;}
  stopPlayback();
  MediaPlayer m=new MediaPlayer();
  player=m;current=name;preparing=true;adapter.notifyDataSetChanged();
  try{
   m.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
   m.setOnPreparedListener(p->{
    if(player!=p||isFinishing())return;
    try{p.start();preparing=false;adapter.notifyDataSetChanged();}
    catch(RuntimeException e){stopPlayback();toast("无法播放这条录音");}
   });
   m.setOnCompletionListener(p->{if(player==p)stopPlayback();});
   m.setOnErrorListener((p,what,extra)->{if(player==p){stopPlayback();toast("无法播放这条录音");}return true;});
   try(FileInputStream audio=new FileInputStream(f)){m.setDataSource(audio.getFD());}
   m.prepareAsync();
  }catch(IOException|RuntimeException e){stopPlayback();toast("无法播放这条录音");}
 }
 private void stopPlayback(){
  MediaPlayer m=player;player=null;current=null;preparing=false;
  if(m!=null){try{m.release();}catch(RuntimeException ignored){}}
  if(adapter!=null)adapter.notifyDataSetChanged();
 }
 private void confirmDelete(String name){
  if(exporting){toast("正在导出，请稍候");return;}
  new AlertDialog.Builder(this).setTitle("删除这条录音？").setMessage("删除豆豆语音内的录音，不影响已导出的副本。")
   .setNegativeButton("取消",null).setPositiveButton("删除",(d,w)->{
    if(name.equals(current))stopPlayback();
    File f=resolve(name);
    if(f==null||!f.delete())toast("无法删除这条录音");
    reload();
   }).show();
 }
 private void export(String name){
  if(exporting||pendingExport!=null){toast("已有导出任务");return;}
  if(resolve(name)==null){toast("找不到该录音");return;}
  stopPlayback();
  Intent out=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
   .setType("audio/mp4").putExtra(Intent.EXTRA_TITLE,"DouVoice-"+name);
  pendingExport=name;
  try{startActivityForResult(out,EXPORT);}
  catch(RuntimeException e){pendingExport=null;toast("找不到系统文件保存界面");}
 }
 @Override protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(request!=EXPORT)return;
  String name=pendingExport;pendingExport=null;
  if(result!=RESULT_OK||data==null||data.getData()==null)return;
  File f=resolve(name);
  if(f==null){toast("录音已不存在");return;}
  Uri target=data.getData();exporting=true;
  new Thread(()->{
   try(FileInputStream in=new FileInputStream(f);OutputStream out=getContentResolver().openOutputStream(target,"wt")){
    if(out==null)throw new IOException("Output unavailable");
    byte[] b=new byte[16384];for(int n;(n=in.read(b))!=-1;)out.write(b,0,n);
    out.flush();
   }catch(IOException|RuntimeException e){
    runOnUiThread(()->{exporting=false;if(!isFinishing()&&!isDestroyed())toast("导出失败，原录音仍保留");});
    return;
   }
   runOnUiThread(()->{exporting=false;if(!isFinishing()&&!isDestroyed())toast("已导出录音");});
  },"local-recording-export").start();
 }
 @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putString("pendingExport",pendingExport);}
 @Override protected void onPause(){stopPlayback();super.onPause();}
 private void toast(String message){Toast.makeText(this,message,Toast.LENGTH_SHORT).show();}
}
