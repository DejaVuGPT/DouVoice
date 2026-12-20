package app.douvoice.ime;

import java.util.concurrent.*;
import java.util.regex.Pattern;

/** One speculative request per recording; no partial text is committed. */
final class PolishPlan implements AutoCloseable {
 interface Editor {String edit(String text)throws Exception;}
 private static final Pattern REVISE=Pattern.compile("不对|改成|改为|算了|不是|更正|重说|前面|刚才|上面|上一|说错|取消|不要了|其实|等等|应该是|补充|撤回|前一|而是|还是|换成|删掉|重新|改一下|我说的是|[“”「」]");
 private final Editor editor;
 private final ExecutorService pool=Executors.newFixedThreadPool(2);
 private String prefix;
 private Future<String> early;
 private volatile boolean closed,finished;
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
 static boolean safeTail(String head,String tail){
  return tail.matches("(?s)^(另外|此外|还有一件事|第二点|第三点|最后一件事|再说|然后再|接下来).*")&&
    !REVISE.matcher(tail).find()&&!tail.contains(head.substring(0,Math.min(6,head.length())));
 }
 static int split(String text){
  if(text.length()<140||REVISE.matcher(text).find())return -1;
  int mid=text.length()/2;
  for(int i=0;i<=mid-45;i++){
   for(int end:new int[]{mid-i,mid+i}){
    if("。！？".indexOf(text.charAt(end-1))>=0&&safeTail(text.substring(0,end),text.substring(end)))return end;
   }
  }
  return -1;
 }
 synchronized void preview(String stable){
  if(finished||closed||early!=null||stable.length()<16||REVISE.matcher(stable).find())return;
  String raw=SpeechClean.clean(stable.trim());
  if(!raw.matches("(?s).+[。！？]$"))return;
  prefix=raw;
  early=pool.submit(()->edit(raw));
 }
 private String edit(String s)throws Exception{
  if(closed)throw new CancellationException();
  String out=editor.edit(s);
  if(out.isEmpty()||!DraftGuard.preserves(s,out))throw new Net.ChangedNumber();
  return out;
 }
 private static String await(Future<String> f)throws Exception{
  try{return f.get();}catch(ExecutionException e){if(e.getCause() instanceof Exception)throw (Exception)e.getCause();throw e;}
 }
 String finish(String text)throws Exception{
  Future<String> first;String head;
  synchronized(this){finished=true;first=early;head=prefix;}
  if(closed)throw new CancellationException();
  if(first!=null&&text.equals(head)){
   return await(first); // Transport already makes at most one automatic retry.
  }
  int cut=split(text);
  if(first!=null&&text.startsWith(head)&&text.length()-head.length()>=12&&!REVISE.matcher(text).find()
    &&safeTail(head,text.substring(head.length()))){
   cut=head.length();
  }else if(first!=null){first.cancel(true);first=null;}
  if(cut<0)return edit(text);
  String left=text.substring(0,cut),right=text.substring(cut);
  if(first==null)first=pool.submit(()->edit(left));
  Future<String> second=pool.submit(()->edit(right));
  try{
   String a=await(first),b=await(second);
   if(!a.matches("(?s).+[。！？.!?]$"))a+=left.charAt(left.length()-1);
   String merged=a+b;
   if(DraftGuard.preserves(text,merged))return merged;
  }catch(Net.ChangedNumber ex){if(closed)throw ex;} // A semantic split fallback is not a network retry.
  return edit(text);
 }
 public synchronized void close(){closed=true;if(early!=null)early.cancel(true);pool.shutdownNow();}
}
