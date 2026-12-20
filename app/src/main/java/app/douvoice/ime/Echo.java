package app.douvoice.ime;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import okhttp3.*;
import org.json.*;

final class Echo extends WebSocketListener implements Closeable {
 static final String URL="wss://dashscope.aliyuncs.com/api-ws/v1/realtime";
 static final String MODEL="qwen3-asr-flash-realtime";
 final CountDownLatch ready=new CountDownLatch(1), done=new CountDownLatch(1);
 final StringBuilder text=new StringBuilder();
 final Set<String> seen=new HashSet<>();
 final String vocab;
 static final class Rejected extends IOException {}
 volatile java.util.function.Consumer<String> preview;
 volatile boolean finishing;
 volatile IOException failure;
 final WebSocket socket;
 Echo(String key,String model,String words){
  this(key,model,words,Net.CLIENT);
 }
 Echo(String key,String model,String words,WebSocket.Factory factory){
  vocab=words;
  socket=factory.newWebSocket(new Request.Builder().url(URL+"?model="+model)
    .header("Authorization","Bearer "+key).header("OpenAI-Beta","realtime=v1").build(),this);
 }
 static boolean valid(String url,String model,String key){
  return URL.equals(url)?model.matches("[a-zA-Z0-9._-]+")&&key.matches("[!-~]+"):Net.valid(url)&&!model.trim().isEmpty();
 }
 static JSONObject event(String type)throws JSONException{
  return new JSONObject().put("type",type).put("event_id","evt_"+UUID.randomUUID());
 }
 static JSONObject update(String words)throws JSONException{
  JSONObject s=new JSONObject().put("modalities",new JSONArray().put("text"))
    .put("input_audio_format","pcm").put("sample_rate",16000)
    .put("turn_detection",new JSONObject().put("type","server_vad").put("threshold",0.2).put("silence_duration_ms",800));
  if(!words.trim().isEmpty())s.put("input_audio_transcription",new JSONObject().put("corpus",
    new JSONObject().put("text",Net.trimTo(words.trim(),3000))));
  return event("session.update").put("session",s);
 }
 void fail(IOException e){failure=e;ready.countDown();done.countDown();}
 @Override public void onFailure(WebSocket w,Throwable e,Response r){
  if(r==null){fail(e instanceof IOException?(IOException)e:new IOException());return;}
  try{
   String delay=r.header("Retry-After");
   fail(new Net.HttpError(r.code(),delay!=null&&!delay.trim().matches("0+")));
  }finally{if(r.body()!=null)r.close();}
 }
 @Override public void onClosing(WebSocket w,int code,String reason){
  if(done.getCount()>0)fail(new IOException());w.close(1000,null);
 }
 @Override public void onMessage(WebSocket w,String message){
  try{
   JSONObject j=new JSONObject(message);
   switch(j.getString("type")){
    case "session.created":if(!w.send(update(vocab).toString()))throw new IOException();break;
    case "session.updated":ready.countDown();break;
    case "conversation.item.input_audio_transcription.completed":
     String id=j.optString("item_id","");
     if(id.isEmpty()||seen.add(id)){
      text.append(j.getString("transcript"));
      java.util.function.Consumer<String> cb=preview;
      if(!finishing&&cb!=null)cb.accept(text.toString());
     }
     break;
    case "session.finished":if(finishing)done.countDown();else fail(new IOException("early finish"));break;
    case "error":case "conversation.item.input_audio_transcription.failed":fail(new Rejected());break;
   }
  }catch(Exception e){fail(new IOException());}
 }
 int sent;
 void flush(byte[] pcm,int length,boolean end)throws Exception{
  if(end&&!ready.await(9,TimeUnit.SECONDS))throw new java.net.SocketTimeoutException();
  if(failure!=null)throw failure;
  if(ready.getCount()>0)return;
  while(sent<length){
   if(failure!=null)throw failure;
   int next=Math.min(sent+3200,length);
   String chunk=Base64.getEncoder().encodeToString(Arrays.copyOfRange(pcm,sent,next));
   if(!socket.send(event("input_audio_buffer.append").put("audio",chunk).toString()))throw new IOException();
   sent=next;
  }
 }
 String finish(byte[] pcm,int length)throws Exception{
  flush(pcm,length,true);
  finishing=true;
  if(!socket.send(event("session.finish").toString())||!done.await(15,TimeUnit.SECONDS))throw new java.net.SocketTimeoutException();
  if(failure!=null)throw failure;
  return text.toString().trim();
 }
 public void close(){socket.cancel();fail(new IOException());}
}
