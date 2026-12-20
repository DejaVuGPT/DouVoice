package app.douvoice.ime;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.*;
public final class DirectPolishSmoke {
 static Fake last;
 static int code=200,calls;
 static String content="请先别发。", reason;
 static void check(boolean b){if(!b)throw new AssertionError();}
 static class Fake extends HttpURLConnection {
  final ByteArrayOutputStream body=new ByteArrayOutputStream(); boolean closed;
  Fake(URL u){super(u);last=this;calls++;}
  public void connect(){}
  public void disconnect(){closed=true;}
  public boolean usingProxy(){return false;}
  public OutputStream getOutputStream(){return body;}
  public int getResponseCode(){return code;}
  public InputStream getInputStream(){
   if(url.getPath().endsWith("/models")){
    JSONObject model=new JSONObject().put("id","qwen-from-directory").put("api",new JSONObject().put("messages",new JSONObject()));
    return new ByteArrayInputStream(new JSONObject().put("data",new JSONArray().put(model)).toString().getBytes(StandardCharsets.UTF_8));
   }
   JSONObject choice=new JSONObject().put("message",new JSONObject().put("content",content));
   if(reason!=null)choice.put("finish_reason",reason);
   String json=new JSONObject().put("choices",new JSONArray().put(choice)).toString();
   return new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8));
  }
 }
 public static void main(String[] args)throws Exception{
  URL.setURLStreamHandlerFactory(p->"https".equals(p)?new URLStreamHandler(){
   protected URLConnection openConnection(URL u){return new Fake(u);}
  }:null);
  String go="https://opencode.ai/inference/go/openai/v1/chat/completions";
  check(Net.polish(go,"fake-local-key",Net.GO_QWEN,"那个，请先别发。","","聊天",60000,"xhigh").equals(content));
  check(last.closed&&calls==1&&last.getRequestMethod().equals("POST")&&!last.getInstanceFollowRedirects());
  check(last.getConnectTimeout()==9000&&last.getReadTimeout()==60000);
  check(last.getRequestProperty("Authorization").equals("Bearer fake-local-key"));
  check(last.getRequestProperty("x-opencode-session").matches("ses_[a-f0-9]{32}"));
  JSONObject p=new JSONObject(last.body.toString(StandardCharsets.UTF_8));
  check(p.getString("model").equals(Net.GO_QWEN)&&p.getString("reasoning_effort").equals("xhigh")&&!p.getBoolean("stream"));
  String semanticPrompt=p.getJSONArray("messages").getJSONObject(0).getString("content");
  check(semanticPrompt.contains("重说、补充、改口、强调")&&semanticPrompt.contains("关系理清后才重新组句"));
  check(semanticPrompt.contains("先用黑白双面打三份")&&semanticPrompt.contains("先备份，再刷入"));
  code=502;
  try{Net.polish(go,"fake-local-key",Net.GO_DEEPSEEK,"请先别发。","");throw new AssertionError();}
  catch(Net.HttpError e){check(e.code==502&&calls==2&&last.closed);}
  code=200;content=ModelSpeed.POLISH_SAMPLE;
  ModelSpeed.polish(go,"fake-local-key",Net.GO_DEEPSEEK);
  check(calls==3&&last.closed&&last.getReadTimeout()==ModelSpeed.LIMIT_MS);
  JSONArray probeMessages=new JSONObject(last.body.toString(StandardCharsets.UTF_8)).getJSONArray("messages");
  String system=probeMessages.getJSONObject(0).getString("content");
  JSONObject trial=new JSONObject(probeMessages.getJSONObject(1).getString("content"));
  check(system.contains("只整理本轮转写")&&system.contains("句尾回头补充"));
  check(trial.getString("本句转写").equals(ModelSpeed.POLISH_SAMPLE)&&!trial.has("同一输入框的近期短句，仅供纠词"));
  check(!system.contains("fake-local-key"));

  check(ModelCatalog.fetch(ModelCatalog.GO,"fake-local-key").contains("qwen-from-directory"));
  check(last.closed&&calls==4&&last.getRequestMethod().equals("GET")&&!last.getInstanceFollowRedirects());
  check(last.getRequestProperty("Authorization")==null&&last.getRequestProperty("x-opencode-session")==null);
  content="先别发。";reason="length";
  try{Net.polish(go,"mock",Net.GO_QWEN,"先别发。后面的正文不能漏。","","",37000);throw new AssertionError();}
  catch(Net.IncompletePolish e){check(calls==5&&last.getReadTimeout()==37000&&last.closed);}
  reason="stop";
  check(Net.polish(go,"mock",Net.GO_QWEN,"先别发。","","",28000).equals(content)&&calls==6&&last.getReadTimeout()==28000);
  try{Net.polish(go,"mock",Net.GO_QWEN,"先别发。","","",0);throw new AssertionError();}
  catch(SocketTimeoutException e){check(calls==6);}
  String fast="none";
  Net.polish(go,"mock",Net.GO_QWEN,"那个，请先别发。","","聊天",60000,fast);
  JSONObject low=new JSONObject(last.body.toString(StandardCharsets.UTF_8));
  check(low.getString("reasoning_effort").equals("none")&&low.getJSONArray("messages").toString().equals(p.getJSONArray("messages").toString()));
  System.out.println("PASS exact same full-input prompt on mock none and xhigh");
  content=ModelSpeed.POLISH_SAMPLE;
  ModelSpeed.polish(go,"mock",Net.GO_QWEN,fast);
  check(new JSONObject(last.body.toString(StandardCharsets.UTF_8)).getString("reasoning_effort").equals("none"));
  ModelSpeed.polish(go,"mock",Net.GO_QWEN,PolishReasoning.DEFAULT);
  check(!new JSONObject(last.body.toString(StandardCharsets.UTF_8)).has("reasoning_effort"));
  String original="先打三份，打三份，黑白双面。封面另外用彩色。";
  content="先用黑白双面打三份。封面另外用彩色。";
  for(String effort:new String[]{"none","xhigh"}){
   int before=calls;
   try(PolishPlan plan=new PolishPlan(t->Net.polish(go,"mock",Net.GO_QWEN,t,"","聊天",37000,effort))){
    PolishResult combined=PolishResult.finish(original,true,true,"",plan::finish);
    check(combined.why==VoiceJournal.Reason.POLISH_APPLIED&&combined.text.equals(content)&&calls==before+1);
   }
  }
  System.out.println("PASS one whole mock model request merges repeated quantity and preserves new conditions at both efforts");
  System.out.println("PASS real production polish routes through Android URLConnection: exact auth, POST, JSON, timeouts, no HTTP replay and probe");
 }
}
