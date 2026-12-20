package app.douvoice.ime;

import java.net.*;
import javax.net.ssl.SSLException;

// Only the final, complete transcript is eligible for cloud cleanup.
final class PolishResult {
 interface Editor { String edit(String whole) throws Exception; }
 final String text, status;
 final VoiceJournal.Reason why;final int code;
 PolishResult(String text,String status){this(text,status,VoiceJournal.Reason.TIMEOUT,0);}
 PolishResult(String text,String status,VoiceJournal.Reason why,int code){this.text=text;this.status=status;this.why=why;this.code=code;}
 void log(android.content.Context c,long task,boolean bubble){VoiceJournal.add(c,task,bubble,VoiceJournal.Step.POLISH,why,code);}
 static String last="";
 static PolishResult finish(String raw,boolean enabled,boolean configured,String vocabulary,Editor edit){
  if(!enabled)return new PolishResult(raw,"润色未开启 · 转写原文",VoiceJournal.Reason.POLISH_OFF,0);
  String local=SpeechClean.clean(raw);
  if(local.isEmpty())local=raw;
  String fallback=SpeechClean.fallback(raw);
  if(SpeechClean.ready(local,vocabulary))return new PolishResult(local,"常用短句 · 本地整理",VoiceJournal.Reason.SHORT_REPLY,0);
  if(!configured)return new PolishResult(fallback,"润色配置不完整 · 本地整理",VoiceJournal.Reason.POLISH_SETTINGS,0);
  try{
   String result=edit.edit(local);
   if(result==null||result.trim().isEmpty())return new PolishResult(fallback,"润色返回空白 · 本地整理",VoiceJournal.Reason.EMPTY_RESPONSE,0);
   if(!DraftGuard.preserves(local,result))throw new Net.ChangedNumber();
   return new PolishResult(result.equals(local)?fallback:result,result.equals(local)?"AI 已检查 · 未改动":"AI 润色完成",result.equals(local)?VoiceJournal.Reason.POLISH_UNCHANGED:null,0);
  }catch(Exception e){return new PolishResult(fallback,reason(e),e instanceof Net.ChangedNumber?VoiceJournal.Reason.GUARDED_NUMBER:VoiceJournal.from(e),VoiceJournal.code(e));}
 }
 static String reason(Exception e){
  if(e instanceof Net.ChangedNumber)return "数字或否定词校验未通过 · 本地整理";
  if(e instanceof Net.HttpError){
   int n=((Net.HttpError)e).code;
   if(n==401||n==403)return "润色密钥或权限错误 · HTTP "+n+" · 本地整理";
   if(n==404)return "找不到润色地址或模型 · HTTP 404 · 本地整理";
   if(n==429)return "润色接口限流或额度不足 · HTTP 429 · 本地整理";
   return "润色接口错误 · HTTP "+n+" · 本地整理";
  }
  if(e instanceof SocketTimeoutException)return "润色超时 · 本地整理";
  if(e instanceof UnknownHostException||e instanceof ConnectException||e instanceof SSLException)return "润色连接失败 · 本地整理";
  return "润色失败 · 本地整理";
 }
 PolishResult timed(long start){
  if(start<=0)return this;
  double seconds=(android.os.SystemClock.elapsedRealtime()-start)/1000.0;
  return new PolishResult(text,status+String.format(java.util.Locale.ROOT," · %.2f 秒",seconds),why,code);
 }
 static void publish(String status){last=status;}
}
