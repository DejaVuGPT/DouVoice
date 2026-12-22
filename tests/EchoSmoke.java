package app.douvoice.ime;
import okhttp3.*;
import okio.ByteString;
import org.json.*;
import java.util.*;
public class EchoSmoke implements WebSocket {
 Request request;WebSocketListener callback;int bytes;
 public Request request(){return request;}
 public long queueSize(){return 0;}
 public boolean send(ByteString x){throw new AssertionError();}
 public boolean close(int code,String reason){return true;}
 public void cancel(){}
 static void check(boolean b){if(!b)throw new AssertionError();}
 public boolean send(String s){
  JSONObject j=new JSONObject(s);
  switch(j.getString("type")){
   case "session.update":
    JSONObject config=j.getJSONObject("session"),vad=config.getJSONObject("turn_detection");
    check(config.getInt("sample_rate")==16000&&vad.getDouble("threshold")==.2&&vad.getInt("silence_duration_ms")==800);
    check(config.toString().contains("豆豆"));
    callback.onMessage(this,"{\"type\":\"session.updated\"}");break;
   case "input_audio_buffer.append":bytes+=Base64.getDecoder().decode(j.getString("audio")).length;break;
   case "session.finish":
    for(String id:new String[]{"一","一","二"})callback.onMessage(this,new JSONObject().put("type","conversation.item.input_audio_transcription.completed").put("item_id",id).put("transcript",id).toString());
    callback.onMessage(this,"{\"type\":\"session.finished\"}");break;
   default:throw new AssertionError();
  }
  return true;
 }
 public static void main(String[] args)throws Exception{
  EchoSmoke fake=new EchoSmoke();
  try(Echo e=new Echo("demo",Echo.MODEL,"豆豆",(req,l)->{fake.request=req;fake.callback=l;return fake;})){
   check(fake.request.header("Authorization").equals("Bearer demo")&&fake.request.header("OpenAI-Beta").equals("realtime=v1"));
   check(!Echo.valid(Echo.URL,"a&b","key")&&!Echo.valid(Echo.URL,Echo.MODEL,""));
   byte[] data=new byte[6400];e.flush(data,1600,false);check(fake.bytes==0);
   e.onMessage(fake,"{\"type\":\"session.created\"}");e.flush(data,3200,false);check(fake.bytes==3200);
   check(e.finish(data,6400).equals("一二")&&fake.bytes==16640);
  }
  check(BubbleRules.threshold(0,9)==6&&BubbleRules.threshold(1,9)==9&&BubbleRules.threshold(2,9)==18);
  check(BubbleRules.clamp(880,48,520)==520&&BubbleRules.clamp(0,48,520)==48);
  System.out.println("PASS Echo simulated WebSocket, headers, VAD, buffering, deduplication, gestures and bounds");
 }
}
