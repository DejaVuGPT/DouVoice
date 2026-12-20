package app.douvoice.ime;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import org.json.*;
public final class NetSmoke {
 static Fake last; static int code=200;static String response;
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 static class Fake extends HttpURLConnection {
  final ByteArrayOutputStream payload=new ByteArrayOutputStream();
  Fake(URL url){super(url);}
  public void connect(){}
  public boolean usingProxy(){return false;}
  public void disconnect(){}
  public OutputStream getOutputStream(){return payload;}
  public InputStream getInputStream(){return new ByteArrayInputStream(response.getBytes(StandardCharsets.UTF_8));}
  public int getResponseCode(){return code;}
 }
 public static void main(String[] args)throws Exception {
  check(Net.valid("https://api.deepseek.com/chat/completions"));
  check(!Net.valid("http://localhost"));
  check(!Net.valid("https://name:pw@localhost"));
  check(!Net.valid("https://localhost/#x"));
  byte[] pcm=new byte[3200];pcm[7]=42; byte[] wav=Net.wav(pcm);
  ByteBuffer data=ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
  check(data.getInt(0)==0x46464952&&data.getInt(4)==3236&&data.getInt(24)==16000&&data.getInt(40)==3200&&wav[51]==42);
  URL.setURLStreamHandlerFactory(proto->!"https".equals(proto)?null:new URLStreamHandler(){
   protected URLConnection openConnection(URL url){last=new Fake(url);return last;}
  });
  response="{\"text\":\" 测试稿 \"}";
  check(Net.transcribe("https://example.test/v1/audio/transcriptions","demo","whisper-1",pcm).equals("测试稿"));
  check(last.getRequestProperty("Content-Type").startsWith("multipart/form-data; boundary="));
  String multipart=new String(last.payload.toByteArray(),StandardCharsets.ISO_8859_1);
  check(multipart.contains("filename=\"dictation.wav\"")&&multipart.contains("RIFF")&&multipart.contains("whisper-1"));
  response=new JSONObject().put("choices",new JSONArray().put(new JSONObject().put("message",new JSONObject().put("content","先别发，试一试。")))).toString();
  String raw="那个，先先别发，试一试。";
  check(Net.polish("https://api.deepseek.com/chat/completions","demo","sample-model",raw,"Codex").equals("先别发，试一试。"));
  JSONObject body=new JSONObject(new String(last.payload.toByteArray(),StandardCharsets.UTF_8));
  check(body.getJSONObject("thinking").getString("type").equals("disabled"));
  check(body.getJSONArray("messages").getJSONObject(1).getString("content").contains(raw));
  check(!last.getInstanceFollowRedirects());
  check(Net.polish("https://opencode.ai/inference/go/openai/v1/chat/completions","demo","sample-model",raw,"").equals("先别发，试一试。"));
  check(last.getRequestProperty("x-opencode-session").startsWith("ses_"));
  check(!new JSONObject(last.payload.toString("UTF-8")).has("reasoning_effort"));
  Net.polish("https://opencode.ai/inference/go/openai/v1/chat/completions","demo","deepseek-v4.1-flash",raw,"");
  check(new JSONObject(last.payload.toString("UTF-8")).getString("reasoning_effort").equals("none"));
  Net.polish("https://example.test/v1/chat/completions","demo","deepseek-v4.1-flash",raw,"");
  check(!new JSONObject(last.payload.toString("UTF-8")).has("reasoning_effort"));
  String go="https://opencode.ai/inference/go/openai/v1/chat/completions";
  check(Net.upgradedModel(go,Net.GO_DEEPSEEK).equals(Net.GO_QWEN));
  check(Net.upgradedModel(go,"glm-5.3-flash").equals("glm-5.3-flash"));
  check(Net.upgradedModel("https://api.deepseek.com/chat/completions",Net.GO_DEEPSEEK).equals(Net.GO_DEEPSEEK));
  check(Net.upgradedModel("https://opencode.ai.fake.example/inference/go/openai/v1/chat/completions",Net.GO_DEEPSEEK).equals(Net.GO_DEEPSEEK));
  Net.polish(go,"demo",Net.GO_QWEN,raw,"");
  JSONObject qwen=new JSONObject(last.payload.toString("UTF-8"));
  check(qwen.getString("model").equals(Net.GO_QWEN)&&qwen.getString("reasoning_effort").equals("none"));
  Net.polish("https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions","demo",Net.GO_QWEN,raw,"");
  check(!new JSONObject(last.payload.toString("UTF-8")).getBoolean("enable_thinking"));
  Net.polish("https://example.test/v1/chat/completions","demo",Net.GO_QWEN,raw,"");
  check(!new JSONObject(last.payload.toString("UTF-8")).has("reasoning_effort"));
  code=401;
  try{Net.polish("https://example.test/v1/chat/completions","demo","sample-model",raw,"");throw new AssertionError();}catch(IOException expected){}
  for(int error:new int[]{401,403,404,429,503}){
   code=error;
   try { Net.transcribe("https://example.test/v1/audio/transcriptions","demo","whisper-1",pcm);throw new AssertionError(); }
   catch(Net.HttpError e){check(e.code==error&&VoiceErrors.api(e).contains(Integer.toString(error)));}
  }
  check(VoiceErrors.api(new java.net.UnknownHostException()).contains("域名"));
  check(VoiceErrors.api(new java.net.SocketTimeoutException()).contains("超时"));
  check(VoiceErrors.api(new JSONException("private payload")).contains("text"));
  check(!VoiceErrors.api(new JSONException("private payload")).contains("private"));
  check(VoiceErrors.offline(13).contains("中文离线语音包"));
  check(VoiceErrors.offline(9).contains("麦克风权限"));
  System.out.println("PASS: HTTPS validation, WAV, multipart, two cleanup providers, 401, redirect protection (mock; no credentials or network)");
 }
}
