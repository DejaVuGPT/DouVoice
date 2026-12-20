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
  check(Net.polish(go,"fake-local-key",Net.GO_QWEN,"那个，请先别发。","","聊天").equals(content));
  check(last.closed&&calls==1&&last.getRequestMethod().equals("POST")&&!last.getInstanceFollowRedirects());
  check(last.getConnectTimeout()==9000&&last.getReadTimeout()==PolishBudget.TIMEOUT_MS);
  check(last.getRequestProperty("Authorization").equals("Bearer fake-local-key"));
  check(last.getRequestProperty("x-opencode-session").matches("ses_[a-f0-9]{32}"));
  JSONObject p=new JSONObject(last.body.toString(StandardCharsets.UTF_8));
  check(p.getString("model").equals(Net.GO_QWEN)&&p.getString("reasoning_effort").equals("none")&&!p.getBoolean("stream"));
  code=502;
  try{Net.polish(go,"fake-local-key",Net.GO_DEEPSEEK,"请先别发。","");throw new AssertionError();}
  catch(Net.HttpError e){check(e.code==502&&calls==2&&last.closed);}
  code=200;content="测试文本";
  ModelSpeed.polish(go,"fake-local-key",Net.GO_DEEPSEEK);
  check(calls==3&&last.closed&&last.getReadTimeout()==ModelSpeed.LIMIT_MS);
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
  System.out.println("PASS real production polish routes through Android URLConnection: exact auth, POST, JSON, timeouts, no retry and probe");
 }
}
