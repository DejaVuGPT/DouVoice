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
 static String last="";
 static PolishResult finish(String raw,boolean enabled,boolean configured,String vocabulary,Editor edit){
  if(!enabled)return new PolishResult(raw,"润色未开启 · 转写原文",VoiceJournal.Reason.POLISH_OFF,0);
  String local=SpeechClean.clean(raw);
  if(local.isEmpty())local=raw;
  String fallback=SpeechClean.fallback(raw);
  if(SpeechClean.ready(local,vocabulary))return new PolishResult(local,"本地整理完成 · 常用短句",VoiceJournal.Reason.SHORT_REPLY,0);
  if(!configured)return new PolishResult(fallback,"本地整理完成 · AI 配置不完整",VoiceJournal.Reason.POLISH_SETTINGS,0);
  try{
   String result=edit.edit(local);
   if(result==null||result.trim().isEmpty())return new PolishResult(fallback,"AI 异常回退 · 润色返回空白",VoiceJournal.Reason.EMPTY_RESPONSE,0);
   if(!DraftGuard.preserves(local,result))throw new Net.ChangedNumber();
   return new PolishResult(result.equals(local)?fallback:result,result.equals(local)?"AI 检查无须修改":"AI 润色完成",result.equals(local)?VoiceJournal.Reason.POLISH_UNCHANGED:VoiceJournal.Reason.POLISH_APPLIED,0);
  }catch(Net.IncompletePolish e){return new PolishResult(raw,"AI 异常回退 · 润色返回不完整 · 转写原文",VoiceJournal.Reason.POLISH_INCOMPLETE,0);}
  catch(SocketTimeoutException e){return timeout(raw);}
  catch(Exception e){return new PolishResult(fallback,"AI 异常回退 · "+reason(e),e instanceof Net.ChangedNumber?VoiceJournal.Reason.GUARDED_NUMBER:VoiceJournal.from(e),VoiceJournal.code(e));}
 }
 static PolishResult timeout(String raw){return new PolishResult(raw,"AI 异常回退 · 润色超时 · 转写原文");}
 static String reason(Exception e){
  if(e instanceof Net.ChangedNumber)return "数字或否定词校验未通过";
  if(e instanceof Net.HttpError){
   int n=((Net.HttpError)e).code;
   if(n==401||n==403)return "润色密钥或权限错误 · HTTP "+n;
   if(n==404)return "找不到润色地址或模型 · HTTP 404";
   if(n==429)return "润色接口限流或额度不足 · HTTP 429";
   return "润色接口错误 · HTTP "+n;
  }
  if(e instanceof SocketTimeoutException)return "润色超时";
  if(e instanceof UnknownHostException||e instanceof ConnectException||e instanceof SSLException)return "润色连接失败";
  return "润色失败";
 }
 PolishResult timed(long start){
  if(start<=0)return this;
  return new PolishResult(text,status+" · "+Math.max(0,RunTiming.now()-start)+" ms",why,code);
 }
 static void publish(String status){last=status;}
}
