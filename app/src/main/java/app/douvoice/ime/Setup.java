package app.douvoice.ime;
import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.view.accessibility.AccessibilityManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import android.view.Gravity;

public final class Setup extends Activity {
 static final String DS="https://api.deepseek.com/chat/completions",OC="https://opencode.ai/inference/go/openai/v1/chat/completions",WH="https://api.openai.com/v1/audio/transcriptions";
 static synchronized SharedPreferences prefs(Context c){
  SharedPreferences p=c.getSharedPreferences("voice",Context.MODE_PRIVATE);
  return p;
 }
 LinearLayout base,box;TextView live;
 static java.lang.ref.WeakReference<Setup> open=new java.lang.ref.WeakReference<>(null);
 static void statusChanged(){Setup a=open.get();if(a!=null)a.sync();}
 TextView summary, lastPolish;Button draft,permissions;
 void sync(){
  if(permissions!=null)permissions.setText(Build.VERSION.SDK_INT<33?"权限与键盘设置":Bubble.instance==null||checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED?"开启麦克风与无障碍权限":"权限管理");
  if(draft!=null)draft.setVisibility(BubbleCapture.recovery==null?8:0);
  if(lastPolish!=null)lastPolish.setText(PolishResult.last.isEmpty()?"尚未测试润色":"最近一次："+PolishResult.last);
  if(live!=null)live.setText(state());if(summary!=null)summary.setText(apiSummary(prefs(this)));}
 static String apiSummary(SharedPreferences p){return (p.getBoolean("cloud",false)?(Echo.URL.equals(p.getString("asr",WH))?"千问实时转写":"音频 API 转写"):"本机离线转写")+(p.getBoolean("clean",false)?(" · "+p.getString("model","AI 润色")):" · 只输出原文");}
 int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 String state(){
  if(Build.VERSION.SDK_INT<33)return "悬浮球需要 Android 13 以上；仍可用语音键盘";
  if(Bubble.instance!=null){
   if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)return "无障碍已连接 · 还需允许麦克风";
   return "麦克风与无障碍权限已开启";
  }
  AccessibilityManager a=getSystemService(AccessibilityManager.class);
  for(android.accessibilityservice.AccessibilityServiceInfo info:a.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)){
   if(info.getResolveInfo()!=null&&getPackageName().equals(info.getResolveInfo().serviceInfo.packageName)&&Bubble.class.getName().equals(info.getResolveInfo().serviceInfo.name))return "系统已开启，服务还没连接；可关开一次系统开关";
  }
  return "系统无障碍未开启";
 }
 @Override public void onResume(){super.onResume();open=new java.lang.ref.WeakReference<>(this);sync();}
 @Override public void onPause(){if(open.get()==this)open.clear();super.onPause();}
 LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
 TextView label(String s,int size,boolean strong){
  TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(strong?0xFF102F37:0xFF526970);if(strong)t.setTypeface(null,Typeface.BOLD);
  t.setLineSpacing(dp(2),1);t.setPadding(0,dp(4),0,dp(6));box.addView(t);return t;
 }
 static int glyph(SharedPreferences p){return p.getBoolean("glyph",false)?R.drawable.microphone:R.drawable.glass;}
 GradientDrawable rounded(int color,int radius){
  GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));return g;
 }
 Button button(String title,Runnable run){
  Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextSize(15);b.setMinHeight(dp(52));
  boolean primary=title.startsWith("保存");
  b.setStateListAnimator(null);b.setGravity((primary?Gravity.CENTER_HORIZONTAL:Gravity.START)|Gravity.CENTER_VERTICAL);
  b.setTextColor(primary?Color.WHITE:0xFF146859);b.setPadding(dp(10),dp(4),dp(10),dp(4));
  b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x24147868),
   rounded(primary?0xFF116A5D:0xFFF0F7F5,14),null));
  if(!primary&&!title.startsWith("‹")){
   android.graphics.drawable.Drawable arrow=getDrawable(R.drawable.arrow);arrow.setTint(0xFF49766E);
   b.setCompoundDrawablesRelativeWithIntrinsicBounds(null,null,arrow,null);
  }
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(5);lp.bottomMargin=dp(3);
  box.addView(b,lp);b.setOnClickListener(v->run.run());return b;
 }
 void banner(){
  card();box.setBackground(rounded(0xFF102F37,24));box.setPadding(dp(20),dp(18),dp(20),dp(18));
  LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);box.addView(row);
  ImageView mark=new ImageView(this);mark.setImageResource(R.drawable.mark);mark.setBackground(rounded(0xFF20454A,17));
  row.addView(mark,new LinearLayout.LayoutParams(dp(54),dp(54)));
  TextView name=new TextView(this);name.setText("豆豆语音");name.setTextSize(25);name.setTypeface(null,Typeface.BOLD);
  name.setTextColor(Color.WHITE);name.setPadding(dp(14),0,0,0);row.addView(name);
  summary=label(apiSummary(prefs(this)),14,false);summary.setTextColor(0xFF9EF1D5);summary.setPadding(0,dp(18),0,0);
  lastPolish=label("尚未测试润色",13,false);lastPolish.setTextColor(0xFF9EF1D5);
 }
 void card(){
  box=vertical();GradientDrawable g=new GradientDrawable();g.setCornerRadius(dp(22));g.setColor(Color.WHITE);box.setBackground(g);box.setPadding(dp(16),dp(14),dp(16),dp(14));
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(14);base.addView(box,lp);
 }
 Switch toggle(String title,boolean on){Switch b=new Switch(this);b.setText(title);b.setTextColor(0xFF173B42);b.setTextSize(16);b.setChecked(on);b.setMinHeight(dp(48));box.addView(b);return b;}
 EditText field(String title,String value,boolean secret,boolean multi){
  label(title,13,false);EditText e=new EditText(this);e.setText(value);e.setSingleLine(!multi);e.setTextSize(15);
  if(secret){e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);e.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);}
  else if(title.contains("URL")){e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);}
  e.setBackground(rounded(0xFFF2F5F6,12));e.setTextColor(0xFF102F37);e.setPadding(dp(12),dp(12),dp(12),dp(12));e.setMinHeight(dp(48));
  if(multi)e.setMinLines(2);e.setSaveEnabled(false);box.addView(e);return e;
 }
 void toast(String v){Toast.makeText(this,v,Toast.LENGTH_SHORT).show();}
 String val(EditText e){return e.getText().toString().trim();}
 static boolean changedHost(String a,String b,String saved,String typed){
  if(saved.isEmpty()||!saved.equals(typed))return false;
  try{return !new java.net.URI(a).getHost().equalsIgnoreCase(new java.net.URI(b).getHost());}catch(Exception e){return true;}
 }
 void clip(){
  String d=BubbleCapture.recovery;if(d==null){toast("暂无待复制草稿");return;}
  ClipData c=ClipData.newPlainText("豆豆语音草稿",d);PersistableBundle b=new PersistableBundle();b.putBoolean("android.content.extra.IS_SENSITIVE",true);
  c.getDescription().setExtras(b);getSystemService(ClipboardManager.class).setPrimaryClip(c);BubbleCapture.recovery=null;sync();toast("草稿已复制");
 }
 @Override public void onCreate(Bundle b){
  super.onCreate(b);SharedPreferences p=prefs(this);
  ScrollView sc=new ScrollView(this);sc.setFillViewport(true);
  base=vertical();base.setBackgroundColor(0xFFF2F5F6);base.setPadding(dp(14),dp(12),dp(14),dp(12));
  base.setFocusableInTouchMode(true);sc.addView(base);setContentView(sc);base.requestFocus();
  getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
  if(Build.VERSION.SDK_INT>=30){
   getWindow().setDecorFitsSystemWindows(false);
   base.setOnApplyWindowInsetsListener((v,i)->{
    android.graphics.Insets bars=i.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout());
    android.graphics.Insets ime=i.getInsets(android.view.WindowInsets.Type.ime());
    base.setPadding(dp(14)+bars.left,dp(12)+bars.top,dp(14)+bars.right,dp(12)+Math.max(bars.bottom,ime.bottom));return i;
   });
   base.requestApplyInsets();
  }
  box=base;String panel=getIntent().getStringExtra("panel");
  if("api".equals(panel)){
   getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
   header("服务设置");apiPanel(p);return;
  }
  if("terms".equals(panel)){header("专用词库");termsPanel(p);return;}
  if("bubble".equals(panel)){header("悬浮球设置");bubblePanel(p);return;}
  if("diagnostics".equals(panel)){header("故障记录");diagnostics();return;}
  if("check".equals(panel)){header("权限管理");checkPanel();return;}
  banner();
  card();
  if(Build.VERSION.SDK_INT>=33){
  Switch bubble=toggle("语音悬浮球",p.getBoolean("bubble",true));
  bubble.setOnCheckedChangeListener((v,on)->{p.edit().putBoolean("bubble",on).apply();if(on&&Bubble.instance==null){toast("请开启系统无障碍");openPanel("check");}else sync();});
  label("点球听写，点 ✓ 填入；长按 3 秒开始本地录音。",14,false);
  if(ScreenTextBridge.available())label("双击截屏取字：离线识别当前窗口里的中英文，可选中复制或复制全文。",14,false);
  button("外观与手势",()->openPanel("bubble"));
  }else label("此系统可使用豆豆语音键盘，请在权限管理中启用。",14,false);
  draft=button("复制未填入的草稿",this::clip);
  draft.setVisibility(BubbleCapture.recovery==null?8:0);
  button("本地录音",()->startActivity(new Intent(this,LocalRecordLibrary.class)));
  card();label("服务与权限",18,true);
  button("语音转写与润色",()->openPanel("api"));
  button("专用词库",()->openPanel("terms"));
  permissions=button("权限管理",()->openPanel("check"));
  card();label("推荐链接",18,true);
  button("GrokBot　打开邀请 ↗",()->openInvitation("https://t.co/4sa9wf1W3D"));
  button("Hark Pro　打开邀请 ↗",()->openInvitation("https://hark.com/r/U2RK3K"));
  label("以上为邀请链接，与语音输入功能无关。",12,false);
 }
 void openInvitation(String url){
  Intent link=new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url));
  link.addCategory(Intent.CATEGORY_BROWSABLE);
  try{startActivity(link);}catch(ActivityNotFoundException x){toast("找不到可打开链接的浏览器");}
 }
 void header(String title){
  Button back=button("‹  返回",this::finish);back.setBackgroundColor(Color.TRANSPARENT);
  label(title,25,true).setPadding(dp(5),0,0,dp(16));
 }
 void openPanel(String panel){startActivity(new Intent(this,Setup.class).putExtra("panel",panel));}
 static int bubbleDiameter(SharedPreferences p){
  return BubbleRules.diameter(p.getInt(BubbleRules.DIAMETER_KEY,0),p.getInt(BubbleRules.LEGACY_SIZE_KEY,1));
 }
 void bubblePanel(SharedPreferences p){
  card();label("玻璃悬浮球",18,true);
  android.widget.FrameLayout sampleHolder=new android.widget.FrameLayout(this);
  sampleHolder.setBackground(rounded(0xFF20454A,16));
  box.addView(sampleHolder,new LinearLayout.LayoutParams(-1,dp(94)));
  ImageView sample=new ImageView(this);sample.setImageResource(glyph(p));
  sample.setScaleType(ImageView.ScaleType.FIT_CENTER);
  int diameter=bubbleDiameter(p),size=dp(diameter);
  sampleHolder.addView(sample,new android.widget.FrameLayout.LayoutParams(size,size,Gravity.CENTER));
  label("悬浮球大小",14,true);
  SeekBar sizeBar=new SeekBar(this);sizeBar.setMax(BubbleRules.MAX_DIAMETER-BubbleRules.MIN_DIAMETER);
  sizeBar.setProgress(diameter-BubbleRules.MIN_DIAMETER);sizeBar.setMinHeight(dp(48));
  sizeBar.setContentDescription("悬浮球大小");box.addView(sizeBar);
  sizeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   boolean dragging;
   void save(int value){
    int next=BubbleRules.MIN_DIAMETER+value;
    if(next!=bubbleDiameter(p))p.edit().putInt(BubbleRules.DIAMETER_KEY,next).apply();
   }
   public void onProgressChanged(SeekBar bar,int value,boolean user){
    int px=dp(BubbleRules.MIN_DIAMETER+value);
    sample.setLayoutParams(new android.widget.FrameLayout.LayoutParams(px,px,Gravity.CENTER));
    if(user&&!dragging)save(value);
   }
   public void onStartTrackingTouch(SeekBar bar){dragging=true;}
   public void onStopTrackingTouch(SeekBar bar){dragging=false;save(bar.getProgress());}
  });
  Switch symbol=toggle("使用麦克风图标",p.getBoolean("glyph",false));
  symbol.setOnCheckedChangeListener((v,on)->{p.edit().putBoolean("glyph",on).apply();sample.setImageResource(glyph(p));});
  int level=p.getInt("transparency",45);
  TextView caption=label("透明度 "+level+"% · 按住时自动变清晰",14,false);
  sample.setImageAlpha(Math.round(255*BubbleRules.alpha(level)));
  SeekBar bar=new SeekBar(this);bar.setMax(80);bar.setProgress(level);bar.setMinHeight(dp(48));
  bar.setContentDescription("悬浮球透明度");box.addView(bar);
  bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar b,int value,boolean user){
    caption.setText("透明度 "+value+"% · 按住时自动变清晰");
    sample.setImageAlpha(Math.round(255*BubbleRules.alpha(value)));
    if(user)p.edit().putInt("transparency",value).apply();
   }
   public void onStartTrackingTouch(SeekBar b){}
   public void onStopTrackingTouch(SeekBar b){}
  });
  card();label("显示位置",18,true);
  Switch pin=toggle("常驻前台",p.getBoolean("pin",true));pin.setOnCheckedChangeListener((v,on)->p.edit().putBoolean("pin",on).apply());
  label("关闭时只在普通文字框旁显示。密码框会隐藏。",14,false);
  LinearLayout parent=box;box=new LinearLayout(this);parent.addView(box);
  Button l=button("靠左",()->p.edit().putBoolean("left",true).remove("horizontal").apply());
  Button rightButton=button("靠右",()->p.edit().putBoolean("left",false).remove("horizontal").apply());
  for(Button btn:new Button[]{l,rightButton}){
   btn.setGravity(Gravity.CENTER);btn.setCompoundDrawables(null,null,null,null);
   LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(3),dp(5),dp(3),0);btn.setLayoutParams(lp);
  }
  box=parent;
  card();label("触控灵敏度",18,true);
  label("上下左右自由拖动，松手即保存位置。手指容易晃动时选防误触。",14,false);
  RadioGroup group=new RadioGroup(this);box.addView(group);
  for(int i=0;i<3;i++){
   RadioButton r=new RadioButton(this);r.setId(100+i);r.setText(new String[]{"灵敏","标准","防误触"}[i]);r.setMinHeight(dp(48));group.addView(r);
  }
  group.check(100+p.getInt("touch",1));
  group.setOnCheckedChangeListener((g,id)->p.edit().putInt("touch",id-100).apply());
  button("恢复默认位置",()->p.edit().remove("horizontal").remove("left").remove("height").apply());

 }
 void preview(){if(Bubble.instance==null){toast("先开启系统无障碍");return;}Bubble.instance.preview();}
 void checkPanel(){
  card();live=label(state(),14,false);
  if(Build.VERSION.SDK_INT>=33)button("开启系统无障碍",()->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
  button("故障记录和导出",()->openPanel("diagnostics"));
  button("检查麦克风权限",()->{if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},4);else toast("麦克风已授权");});

  if(Build.VERSION.SDK_INT>=33){
   label("保留常用键盘，只需允许麦克风并在无障碍中开启豆豆语音悬浮球。",14,false);
   return;
  }
  card();label("备用语音键盘",18,true);label("请先在系统设置启用豆豆语音键盘，再选择它进行听写。",14,false);
  button("打开系统键盘设置",()->startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
  button("切换键盘",()->getSystemService(InputMethodManager.class).showInputMethodPicker());
 }
 void diagnostics(){
  card();label("保留最近 50 条填字、失败、跳过或回退记录。只存在手机，不自动上传。",14,false);
  button("导出诊断 TXT",()->{
   Intent save=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain")
    .putExtra(Intent.EXTRA_TITLE,"豆豆语音-诊断.txt");
   try{startActivityForResult(save,43);}catch(ActivityNotFoundException ex){toast("找不到系统文件保存界面");}
  });
  TextView report=label(VoiceJournal.report(this),13,false);report.setTextIsSelectable(true);
  button("清空记录",()->new android.app.AlertDialog.Builder(this).setMessage("清空本机故障记录？已导出的文件不会删除。")
   .setPositiveButton("清空",(dialog,which)->{VoiceJournal.clear(this);report.setText(VoiceJournal.report(this));})
   .setNegativeButton("取消",null).show());
 }
 @Override protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(request!=43||result!=RESULT_OK||data==null||data.getData()==null)return;
  android.net.Uri uri=data.getData();
  String report=VoiceJournal.report(this);
  new Thread(()->{
   try(java.io.OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
    if(out==null)throw new java.io.IOException();
    out.write(report.getBytes(java.nio.charset.StandardCharsets.UTF_8));
   }catch(Exception e){runOnUiThread(()->toast("导出失败，请重新选择保存位置"));return;}
   runOnUiThread(()->toast("诊断 TXT 已保存"));
  },"diagnostic-export").start();
 }
 void termsPanel(SharedPreferences p){
  card();label("记住一次纠错",18,true);
  label("保存常听错的词和正确写法。语境可填「代码，测试」等提示词，只改同一句里出现提示词的错词。留空表示精确命中就改。",13,false);
  label("词条保存在本机，不读取聊天记录。启用云润色时，发给润色服务的是纠错后的本次听写正文和原有个人词表。",13,false);
  LinearLayout rows=vertical();
  button("新增纠错",()->termEditor(p,rows,-1));box.addView(rows);refreshTerms(p,rows);
 }
 java.util.List<TermCorrections.Entry> terms(SharedPreferences p){return TermCorrections.read(p.getString(TermCorrections.PREF,"[]"));}
 void refreshTerms(SharedPreferences p,LinearLayout rows){
  LinearLayout parent=box;box=rows;rows.removeAllViews();
  java.util.List<TermCorrections.Entry> entries=terms(p);
  if(entries.isEmpty())label("还没有纠错词条",13,false);
  else for(int i=0;i<entries.size();i++){
   final int index=i;TermCorrections.Entry e=entries.get(i);
   button(e.wrong+" → "+e.right,()->termEditor(p,rows,index));
   if(!e.context.isEmpty())label("语境："+e.context,12,false);
  }
  box=parent;
 }
 void termEditor(SharedPreferences p,LinearLayout rows,int index){
  java.util.List<TermCorrections.Entry> entries=terms(p);
  if(index<0&&entries.size()>=TermCorrections.LIMIT){toast("最多 100 条，请先删掉不再用的词");return;}
  TermCorrections.Entry old=index<0?new TermCorrections.Entry("","",""):entries.get(index);
  LinearLayout parent=box;box=vertical();box.setPadding(dp(20),dp(8),dp(20),dp(8));LinearLayout form=box;
  EditText wrong=field("经常被听成",old.wrong,false,false),right=field("正确写法",old.right,false,false),
   context=field("适用语境（选填，多个用逗号隔开）",old.context,false,false);
  wrong.setHint("例：扣德克斯");right.setHint("例：Codex");context.setHint("例：代码，测试");
  wrong.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(60)});
  right.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(60)});
  context.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(120)});
  box=parent;
  AlertDialog.Builder builder=new AlertDialog.Builder(this).setTitle(index<0?"记住一次纠错":"编辑纠错").setView(form)
   .setNegativeButton("取消",null).setPositiveButton("保存",null);
  if(index>=0)builder.setNeutralButton("删除",(d,w)->new AlertDialog.Builder(this).setMessage("删除这条纠错？")
   .setNegativeButton("取消",null).setPositiveButton("删除",(a,b)->{entries.remove(index);saveTerms(p,rows,entries);}).show());
  AlertDialog dialog=builder.create();dialog.show();
  dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
   TermCorrections.Entry e=new TermCorrections.Entry(val(wrong),val(right),val(context));
   if(!e.valid()){toast("请填不同的词，保留数字和否定；语境不能只填错词或正确词");return;}
   if(TermCorrections.duplicate(entries,e,index)){wrong.setError("已有这条错词，可编辑原词条");return;}
   if(index<0)entries.add(e);else entries.set(index,e);
   saveTerms(p,rows,entries);dialog.dismiss();toast("已记住这条纠错");
  });
 }
 void saveTerms(SharedPreferences p,LinearLayout rows,java.util.List<TermCorrections.Entry> entries){
  p.edit().putString(TermCorrections.PREF,TermCorrections.encode(entries)).apply();refreshTerms(p,rows);
 }
 final class Picker {
  final ModelCatalog catalog;
  final Button provider,models;
  final EditText secret;
  final TextView hint;
  SpeedControl speed;
  Runnable afterRender;
  int generation;
  Picker(SharedPreferences p){
   catalog=new ModelCatalog(p.getString("polishProfiles","[]"),p.getString("url",OC),p.getString("model",""),p.getString("key",""));
   provider=button("",this::pickProvider);
   secret=field("API Key", "",true,false);
   secret.addTextChangedListener(new android.text.TextWatcher(){
    public void beforeTextChanged(CharSequence s,int a,int b,int c){}
    public void onTextChanged(CharSequence s,int a,int b,int c){generation++;}
    public void afterTextChanged(android.text.Editable s){}
   });
   secret.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
   models=button("",this::pickModel);
   hint=label("",13,false);
   render();
  }
  void remember(){
   String k=val(secret);
   if(!catalog.active.key.isEmpty()&&!catalog.active.key.equals(k)){
    catalog.active.clearUnverifiedChoices();
   }
   catalog.active.key=k;
  }
  void render(){
   generation++;
   if(speed!=null)speed.reset();
   ModelCatalog.Profile a=catalog.active;
   provider.setText("接口    "+ModelCatalog.name(a.url));
   secret.setText(a.key);
   models.setText(a.model.isEmpty()?"选择模型":"模型    "+a.model);
   hint.setText(a.key.isEmpty()?"填入该接口的 Key，再选择模型。":"切换模型会沿用此接口的 Key。");
   if(afterRender!=null)afterRender.run();
  }
  void pickProvider(){
   remember();
   java.util.List<String> urls=new java.util.ArrayList<>(catalog.all.keySet());
   String[] names=new String[urls.size()+1];
   for(int i=0;i<urls.size();i++)names[i]=ModelCatalog.name(urls.get(i));
   names[urls.size()]="+ 添加兼容接口";
   new AlertDialog.Builder(Setup.this).setTitle("润色接口")
    .setSingleChoiceItems(names,urls.indexOf(catalog.active.url),(dlg,i)->{
     dlg.dismiss();
     if(i==urls.size())enter(true);
     else{catalog.use(urls.get(i));render();}
    }).setNegativeButton("取消",null).show();
  }
  void enter(boolean address){
   EditText input=new EditText(Setup.this);input.setSingleLine(true);
   input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
   input.setHint(address?"https://example.com/v1":"填写完整模型 ID");
   AlertDialog dlg=new AlertDialog.Builder(Setup.this).setTitle(address?"接口地址或 Base URL":"手动填写模型")
    .setView(input).setPositiveButton("使用",null).setNegativeButton("取消",null).show();
   dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
    String s=val(input);
    if(address){
     s=ModelCatalog.endpoint(s);
     if(s.isEmpty()||java.net.URI.create(s).getRawQuery()!=null){input.setError("请填写不含密钥和查询参数的 HTTPS 地址");return;}
     catalog.use(s);
    }else{
     if(s.isEmpty()||s.length()>160){input.setError("请检查模型 ID");return;}
     catalog.active.select(s);
    }
    dlg.dismiss();render();
   });
  }
  void pickModel(){
   remember();
   if(catalog.active.choices.isEmpty())refreshModels();
   else showChoices();
  }
  void showChoices(){
   ModelCatalog.Profile a=catalog.active;
   String[] items=a.choices.toArray(new String[0]);
   AlertDialog.Builder b=new AlertDialog.Builder(Setup.this).setTitle(a.listTitle())
    .setSingleChoiceItems(items,new java.util.ArrayList<>(a.choices).indexOf(a.model),(dlg,i)->{
     a.select(items[i]);dlg.dismiss();render();
    }).setNeutralButton("手动填写",(dlg,w)->enter(false)).setNegativeButton("取消",null);
   if(!ModelCatalog.modelsUrl(a.url).isEmpty())b.setPositiveButton("刷新列表",(dlg,w)->refreshModels());
   b.show();
  }
  void refreshModels(){
   ModelCatalog.Profile a=catalog.active;
   String key=a.key;
   if(ModelCatalog.modelsUrl(a.url).isEmpty()||key.isEmpty()&&!OC.equals(a.url)){showChoices();return;}
   int request=++generation;
   hint.setText("正在获取模型…");
   new Thread(()->{
    java.util.List<String> ids=new java.util.ArrayList<>();
    String error="";
    try{ids.addAll(ModelCatalog.fetch(a.url,key));}
    catch(Net.HttpError e){error="（HTTP "+e.code+"）";}
    catch(java.io.InterruptedIOException e){error="（连接超时）";}
    catch(java.net.UnknownHostException e){error="（无法解析域名）";}
    catch(org.json.JSONException e){error="（返回格式异常）";}
    catch(Exception ignored){error="（连接失败）";}
    String detail=error;
    runOnUiThread(()->{
     if(isFinishing()||isDestroyed()||request!=generation||a!=catalog.active||!OC.equals(a.url)&&!key.equals(val(secret)))return;
     if(ids.isEmpty()){
      String shown=OC.equals(a.url)?(a.onlineCatalog?"上次目录":"官方备用目录")+" "+a.choices.size()+" 个":"可手动填写";
      hint.setText("刷新失败"+detail+"，当前显示"+shown+"。");toast("刷新失败"+detail+"，"+shown);
     }else{
      a.replaceOnline(ids);hint.setText("已获取 "+ids.size()+" 个模型");
     }
     models.post(()->{if(!isFinishing()&&!isDestroyed()&&request==generation&&a==catalog.active&&hasWindowFocus())showChoices();});
    });
   },"model-list").start();
  }
 }
 final class SpeedControl {
  final Button start;
  final TextView status;
  Thread requestThread;
  final android.os.Handler clock=new android.os.Handler(android.os.Looper.getMainLooper());
  Runnable timeout;
  int revision;
  SpeedControl(String title,Runnable action){
   start=button(title,action);
   status=label("",13,false);
   status.setVisibility(android.view.View.GONE);
  }
  void show(String message){status.setText(message);status.setVisibility(android.view.View.VISIBLE);}
  void stop(){
   revision++;
   if(timeout!=null){clock.removeCallbacks(timeout);timeout=null;}
   if(requestThread!=null){requestThread.interrupt();requestThread=null;}
   start.setEnabled(true);
  }
  void reset(){
   stop();
   status.setText("");
   status.setVisibility(android.view.View.GONE);
  }
  void run(String model,boolean audio,SpeedTask probe){
   if(requestThread!=null)return;
   final int request=++revision;
   final long began=android.os.SystemClock.elapsedRealtime();
   start.setEnabled(false);show("正在请求 "+model+"…");
   timeout=()->{
    if(request!=revision)return;
    stop();
    if(!isFinishing()&&!isDestroyed())show(model+"：12 秒内未收到响应");
   };
   requestThread=new Thread(()->{
    String result;
    try{result=model+"：实际响应 "+probe.run()+" 毫秒";}
    catch(Exception e){result=model+"：测速失败（"+Math.max(0,android.os.SystemClock.elapsedRealtime()-began)+" 毫秒），"+ModelSpeed.failure(e,audio);}
    String message=result;
    runOnUiThread(()->{
     if(request!=revision)return;
     stop();
     if(!isFinishing()&&!isDestroyed())show(message);
    });
   },audio?"speed-asr":"speed-polish");
   clock.postDelayed(timeout,ModelSpeed.LIMIT_MS);
   requestThread.start();
  }
 }
 interface SpeedTask {long run() throws Exception;}
 void clearSpeedOnEdit(EditText input,SpeedControl speed){
  input.addTextChangedListener(new android.text.TextWatcher(){
   public void beforeTextChanged(CharSequence s,int a,int n,int c){}
   public void onTextChanged(CharSequence s,int a,int before,int count){speed.reset();}
   public void afterTextChanged(android.text.Editable s){}
  });
 }
 void apiPanel(SharedPreferences p){
  card();
  Switch clean=toggle("AI 润色",p.getBoolean("clean",false));
  label("打开开关可测试润色模型，测试不会保存设置。",12,false);
  LinearLayout polishGroup=vertical();box.addView(polishGroup);box=polishGroup;
  Picker picker=new Picker(p);
  String[] prefsByModel={p.getString(PolishReasoning.PREF,"{}")};
  Button reasoning=button("",()->{});
  label("仅显示已确认的模型原生档位。按模型保存，点「确认」后应用到听写。",12,false);
  label("测速只发送内置测试文字，不发送草稿或词表，服务商可能计费。",12,false);
  SpeedControl polishSpeed=new SpeedControl("测试润色模型速度",()->{});
  picker.speed=polishSpeed;
  Runnable renderReasoning=()->{
   ModelCatalog.Profile a=picker.catalog.active;
   java.util.List<String> options=PolishReasoning.options(a.url,a.model);
   String chosen=PolishReasoning.saved(prefsByModel[0],a.url,a.model);
   reasoning.setEnabled(options.size()>1);
   reasoning.setText("润色推理    "+PolishReasoning.label(chosen));
  };
  reasoning.setOnClickListener(v->{
   ModelCatalog.Profile a=picker.catalog.active;
   String model=a.model,url=a.url;
   java.util.List<String> options=PolishReasoning.options(url,model);
   String[] labels=new String[options.size()];
   for(int idx=0;idx<options.size();idx++)labels[idx]=PolishReasoning.label(options.get(idx));
   String selected=PolishReasoning.saved(prefsByModel[0],url,model);
   new AlertDialog.Builder(Setup.this).setTitle("模型原生推理档位")
    .setSingleChoiceItems(labels,options.indexOf(selected),(dlg,idx)->{
     prefsByModel[0]=PolishReasoning.save(prefsByModel[0],url,model,options.get(idx));
     dlg.dismiss();polishSpeed.reset();renderReasoning.run();
    }).setNegativeButton("取消",null).show();
  });
  picker.afterRender=renderReasoning;renderReasoning.run();
  clearSpeedOnEdit(picker.secret,polishSpeed);
  polishSpeed.start.setOnClickListener(v->{
   String url=picker.catalog.active.url,model=picker.catalog.active.model,key=val(picker.secret);
   if(!ModelSpeed.validPolish(url,key,model)){polishSpeed.show("请输入有效的润色 Key，并选择模型。");return;}
   String effort=PolishReasoning.saved(prefsByModel[0],url,model);
   polishSpeed.run(model+" · "+PolishReasoning.label(effort),false,()->ModelSpeed.polish(url,key,model,effort));
  });
  label("完整句子可提前润色，取消无法撤回已发送的文字。",12,false);
  polishGroup.setVisibility(clean.isChecked()?0:8);
  clean.setOnCheckedChangeListener((v,on)->{polishSpeed.reset();polishGroup.setVisibility(on?0:8);});
  card();
  Button asrButton=button("语音转写    "+(p.getBoolean("cloud",false)?(Echo.URL.equals(p.getString("asr",WH))?"千问实时":"音频 API"):"离线"),()->{});
  LinearLayout details=vertical();box.addView(details);details.setVisibility(8);
  asrButton.setOnClickListener(v->details.setVisibility(details.getVisibility()==0?8:0));
  box=details;
  Switch cloud=toggle("云端转写",p.getBoolean("cloud",false));
  label("千问实时上传音频和词表。兼容模式在结束后上传录音。关闭后使用本机识别。",13,false);
  LinearLayout asrGroup=vertical();box.addView(asrGroup);box=asrGroup;
  EditText asr=field("转写 URL",p.getString("asr",WH),false,false);
  EditText am=field("转写模型",p.getString("am","whisper-1"),false,false);
  EditText ak=field("转写 API Key",p.getString("ak",""),true,false);
  java.util.Map<String,String[]> audio=new java.util.HashMap<>();
  java.util.function.Consumer<String> change=target->{
   String old=val(asr);
   if(old.equals(target))return;
   if(!changedHost(p.getString("asr",WH),old,p.getString("ak",""),val(ak)))
    audio.put(old,new String[]{val(am),val(ak)});
   String[] saved=audio.get(target);
   asr.setText(target);am.setText(saved!=null?saved[0]:target.equals(WH)?"whisper-1":Echo.MODEL);
   ak.setText(saved!=null?saved[1]:"");
  };
  button("千问实时",()->change.accept(Echo.URL));
  button("OpenAI 录完转写",()->change.accept(WH));
  label("测速使用内置合成语音，不调用麦克风或发送词表。服务商可能计费，结果不会保存设置。",12,false);
  SpeedControl asrSpeed=new SpeedControl("测试转写模型速度",()->{});
  for(EditText input:new EditText[]{asr,am,ak})clearSpeedOnEdit(input,asrSpeed);
  asrSpeed.start.setOnClickListener(v->{
   String url=val(asr),model=val(am),key=val(ak);
   if(changedHost(p.getString("asr",WH),url,p.getString("ak",""),key)){
    asrSpeed.show("转写域名已变化，请填写对应的 Key。");return;
   }
   if(!ModelSpeed.validAsr(url,key,model)){asrSpeed.show("请检查转写地址、模型和 Key。");return;}
   asrSpeed.run(model,true,()->{
    byte[] pcm=ModelSpeed.readSample(getResources().openRawResource(R.raw.model_speed_sample));
    return ModelSpeed.asr(url,key,model,pcm);
   });
  });
  asrGroup.setVisibility(cloud.isChecked()?0:8);
  cloud.setOnCheckedChangeListener((v,on)->{asrSpeed.reset();asrGroup.setVisibility(on?0:8);});
  card();
  Button terms=button("个人词表",()->{});
  LinearLayout words=vertical();box.addView(words);words.setVisibility(8);box=words;
  terms.setOnClickListener(v->words.setVisibility(words.getVisibility()==0?8:0));
  EditText vocab=field("每行一个术语，随转写或润色请求发送",p.getString("vocab",""),false,true);
  box=base;
  Button confirm=button("保存",()->{
   picker.remember();
   ModelCatalog.Profile a=picker.catalog.active;
   if(clean.isChecked()&&(a.model.isEmpty()||a.key.isEmpty())){toast("请填写润色 Key 并选择模型");return;}
   if(cloud.isChecked()&&!Echo.valid(val(asr),val(am),val(ak))){details.setVisibility(0);toast("请检查语音转写配置");return;}
   if(changedHost(p.getString("asr",WH),val(asr),p.getString("ak",""),val(ak))){details.setVisibility(0);toast("转写域名已变化，请更换对应的 Key");return;}
   p.edit().putBoolean("cloud",cloud.isChecked()).putBoolean("clean",clean.isChecked()).putString("asr",val(asr)).putString("am",val(am)).putString("ak",val(ak))
    .putString("polishProfiles",picker.catalog.save()).putString(PolishReasoning.PREF,prefsByModel[0]).putString("url",a.url).putString("model",a.model).putString("key",a.key).putString("vocab",val(vocab)).apply();
   finish();
  });
  confirm.setText("确认");
 }
}
