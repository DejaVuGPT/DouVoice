package app.douvoice.ime;
import android.content.Context;
import android.content.SharedPreferences;
import java.util.concurrent.atomic.AtomicLong;
import java.text.SimpleDateFormat;
import java.util.*;

final class VoiceJournal {
 enum Step { CAPTURE, TRANSCRIBE, POLISH, INSERT }
 enum Reason {
  CARD_NOT_OPEN, MIC_PERMISSION, MIC_FAILED, TOO_SHORT, NO_OFFLINE_SERVICE, ASR_SETTINGS,
  ASR_OFFLINE_ERROR, ASR_FAILED, EMPTY_TRANSCRIPT, TIMEOUT, NETWORK, RECONNECTING, RETRY_EXPIRED,
  POLISH_OFF, SHORT_REPLY, POLISH_SETTINGS, POLISH_UNCHANGED, EMPTY_RESPONSE, AUTH, NOT_FOUND,
  LIMIT, HTTP, RESPONSE, GUARDED_NUMBER, CANCELLED, INTERRUPTED, TARGET_CHANGED, TARGET_UNAVAILABLE, INPUT_REJECTED, WINDOW_PENDING, WRITE_REQUESTED, WRITE_CONFIRMED, WRITE_EMPTY
 }
 private static final AtomicLong next=new AtomicLong(System.currentTimeMillis());
 private static final int CAP=50;
 static long task(){return next.incrementAndGet();}
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("diagnostics",Context.MODE_PRIVATE);}
 static int code(int n){return (n>=100&&n<=599)||(n>=1&&n<=15)?n:0;}
 static Reason from(Exception e){if(e instanceof Net.HttpError){int n=((Net.HttpError)e).code;
  return n==401||n==403?Reason.AUTH:n==404?Reason.NOT_FOUND:n==429?Reason.LIMIT:Reason.HTTP;
 }
  if(e instanceof java.net.SocketTimeoutException)return Reason.TIMEOUT;
  if(e instanceof java.io.IOException)return Reason.NETWORK;
  return Reason.RESPONSE;
 }
 static int code(Exception e){return e instanceof Net.HttpError?code(((Net.HttpError)e).code):0;}
 static synchronized void add(Context c,long id,boolean bubble,Step step,Reason reason,int n){
  if(id<=0||reason==null)return;
  SharedPreferences p=prefs(c);
  String row=System.currentTimeMillis()+"\t"+id+"\t"+(bubble?"悬浮球":"键盘")+"\t"+step.name()+"\t"+reason.name()+"\t"+code(n);
  p.edit().putString("events",append(row,p.getString("events",""))).apply();
 }
 static String append(String row,String old){
  StringBuilder b=new StringBuilder(row);
  if(!old.isEmpty()){String[] records=old.split("\n");for(int i=0;i<Math.min(CAP-1,records.length);i++)b.append('\n').append(records[i]);}
  return b.toString();
 }
 static synchronized void clear(Context c){prefs(c).edit().remove("events").apply();}
 static String report(Context c){return report(prefs(c).getString("events",""),"0.1.27");}
 static String report(String events,String version){
  StringBuilder b=new StringBuilder("豆豆语音诊断 / ").append(version).append("\n仅设备内记录；不含音频、转写文字、密钥或输入应用。\n\n时间（手机当地时间） | 任务 | 入口 | 阶段 | 状态 | 代码\n");
  if(events.isEmpty())return b.append("暂无诊断记录。").toString();
  SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.ROOT);
  for(String row:events.split("\n")){
   String[] a=row.split("\t",-1);
   if(a.length!=6)continue;
   try{
    Step step=Step.valueOf(a[3]);Reason reason=Reason.valueOf(a[4]);
    b.append(f.format(new Date(Long.parseLong(a[0])))).append(" | ").append(Long.parseLong(a[1])).append(" | ")
     .append(a[2].equals("悬浮球")?"悬浮球":"键盘").append(" | ").append(label(step)).append(" | ").append(label(reason));
    int n=code(Integer.parseInt(a[5]));if(n!=0)b.append(" | ").append(n);b.append('\n');
   }catch(IllegalArgumentException ignored){}
  }
  return b.toString();
 }
 static String label(Step s){switch(s){case CAPTURE:return "录音";case TRANSCRIBE:return "转写";case POLISH:return "润色";default:return "填字";}}
 static String label(Reason r){
  switch(r){
   case CARD_NOT_OPEN:return "录音卡未打开";case MIC_PERMISSION:return "麦克风未授权";case MIC_FAILED:return "录音失败";case TOO_SHORT:return "录音太短";
   case NO_OFFLINE_SERVICE:return "系统离线识别不可用";case ASR_SETTINGS:return "转写未配置";case ASR_OFFLINE_ERROR:return "系统离线识别报错";
   case ASR_FAILED:return "转写失败";case EMPTY_TRANSCRIPT:return "未识别到有效文字";case TIMEOUT:return "超时";case NETWORK:return "连接异常";
   case RECONNECTING:return "连接中断，尝试重连";case RETRY_EXPIRED:return "等待重试超时";
   case POLISH_OFF:return "润色关闭，跳过";case SHORT_REPLY:return "常用短句，本地整理";case POLISH_SETTINGS:return "润色配置不完整，回退本地";
   case POLISH_UNCHANGED:return "AI 已检查，未改动";case EMPTY_RESPONSE:return "接口返回空白";case AUTH:return "接口鉴权失败";case LIMIT:return "接口限流或额度不足";
   case NOT_FOUND:return "接口地址或模型不存在";case HTTP:return "接口请求失败";case RESPONSE:return "接口处理出错";
   case GUARDED_NUMBER:return "数字或否定词校验未通过，回退本地";case CANCELLED:return "手动取消";case INTERRUPTED:return "流程中止，未填入";
   case WINDOW_PENDING:return "原窗口尚未恢复";case WRITE_CONFIRMED:return "已确认填入";case WRITE_REQUESTED:return "已请求填字，未核实";case WRITE_EMPTY:return "请求后输入框仍为空";
   case TARGET_CHANGED:return "原输入目标已变更";case TARGET_UNAVAILABLE:return "没有可用的输入框";default:return "输入框未接收";
  }
 }
}
