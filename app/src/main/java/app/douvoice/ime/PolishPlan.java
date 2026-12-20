package app.douvoice.ime;

import java.util.concurrent.CancellationException;

// A dictation is polished once, after transcription has finished.
final class PolishPlan implements AutoCloseable {
 interface Editor {String edit(String text)throws Exception;}
 private final Editor editor;
 private volatile boolean closed;
 private boolean started;
 PolishPlan(Editor editor){this.editor=editor;}
 static String style(String pkg,boolean search){
  if(search)return "搜索框里保留原查询和限定条件，不补句号。";
  if(pkg==null)return "";
  switch(pkg){
   case "com.tencent.mm":case "com.tencent.mobileqq":case "org.telegram.messenger":return "聊天消息，保留随意口吻和语气，不套用书面格式。";
   case "com.openai.chatgpt":case "com.anthropic.claude":return "技术指令，保留全部约束、英文标识和路径，不回答问题。";
   case "com.google.android.gm":case "com.microsoft.office.outlook":return "邮件正文，语气得体，不添加称呼、署名。";
   case "com.google.android.keep":case "com.miui.notes":return "笔记按主题分段，勿删细节。";
   default:return "";
  }
 }
 String finish(String text)throws Exception{
  synchronized(this){if(closed||started)throw new CancellationException();started=true;}
  String out=editor.edit(text);
  if(closed)throw new CancellationException();
  if(out.isEmpty()||!DraftGuard.preserves(text,out))throw new Net.ChangedNumber();
  return out;
 }
 @Override public synchronized void close(){closed=true;}
}
