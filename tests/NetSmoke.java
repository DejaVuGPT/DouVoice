package app.douvoice.ime;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import org.json.*;
import okhttp3.*;
public final class NetSmoke {
 static Request last;static int code=200,calls;static String response,until,priorSession,priorBody;static byte[] payload;
 static IOException firstFailure;static Integer firstCode;
 static final OkHttpClient FAKE=Net.CLIENT.newBuilder().addInterceptor(chain->{
  last=chain.request();okio.Buffer buffer=new okio.Buffer();last.body().writeTo(buffer);payload=buffer.readByteArray();calls++;
  if(firstFailure!=null){IOException failure=firstFailure;firstFailure=null;throw failure;}
  int n=code;
  if(firstCode!=null){n=firstCode;firstCode=null;priorSession=last.header("x-opencode-session");priorBody=new String(payload,StandardCharsets.UTF_8);}
  Response.Builder reply=new Response.Builder().request(last).protocol(Protocol.HTTP_1_1)
     .code(n).message("mock").body(ResponseBody.create(MediaType.parse("application/json"),response));
  if(until!=null)reply.header("Retry-After",until);
  if(n==302)reply.header("Location","https://different.test");
  return reply.build();
 }).build();
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 static String text(String url,String key,String model,byte[] pcm)throws Exception{
  return Net.transcribe(url,key,model,pcm,null,FAKE);
 }
 static String polish(String url,String key,String model,String raw,String vocab)throws Exception{
  java.util.List<String> levels=PolishReasoning.options(url,model);
  return polishWith(url,key,model,raw,vocab,levels.get(levels.size()-1),null);
 }
 // Echo request body over DouVoice's OkHttp request path (mock transport).
 static String polishWith(String url,String key,String model,String raw,String vocab,String effort,Net.RetryObserver observer)throws Exception{
  JSONObject body=EchoPolisher.buildRequestBody(new EchoPolisher.Settings(model,Vocab.parse(vocab),url,effort),raw,null);
  return SSEChunkParser.wholeContent(Net.request(url,key,"application/json",body.toString().getBytes(StandardCharsets.UTF_8),observer,FAKE).toString());
 }
 public static void main(String[] args)throws Exception {
  check(Net.valid("https://api.deepseek.com/chat/completions"));
  check(!Net.valid("http://localhost"));
  check(!Net.valid("https://name:pw@localhost"));
  check(!Net.valid("https://localhost/#x"));
  byte[] pcm=new byte[3200];pcm[7]=42; byte[] wav=Net.wav(pcm);
  ByteBuffer data=ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
  check(data.getInt(0)==0x46464952&&data.getInt(4)==3236&&data.getInt(24)==16000&&data.getInt(40)==3200&&wav[51]==42);
  response="{\"text\":\" 测试稿 \"}";
  check(text("https://example.test/v1/audio/transcriptions","demo","whisper-1",pcm).equals("测试稿"));
  check(last.body().contentType().toString().startsWith("multipart/form-data; boundary="));
  String multipart=new String(payload,StandardCharsets.ISO_8859_1);
  check(multipart.contains("filename=\"dictation.wav\"")&&multipart.contains("RIFF")&&multipart.contains("whisper-1"));
  response=new JSONObject().put("choices",new JSONArray().put(new JSONObject().put("message",new JSONObject().put("content","先别发，试一试。")))).toString();
  String raw="那个，先先别发，试一试。";
  check(polish("https://api.deepseek.com/chat/completions","demo","deepseek-flash",raw,"Codex").equals("先别发，试一试。"));
  JSONObject body=new JSONObject(new String(payload,StandardCharsets.UTF_8));
  check(body.getJSONObject("thinking").getString("type").equals("enabled")&&body.getString("reasoning_effort").equals("max"));
  check(body.getJSONArray("messages").getJSONObject(1).getString("content").contains("<transcript>\n"+raw+"\n</transcript>"));
  check(body.getBoolean("stream")&&!body.has("temperature"));
  check(body.getJSONArray("messages").getJSONObject(0).getString("content").endsWith("个人词表与术语参考：\n常用专词与正确拼写：Codex"));
  check(!Net.CLIENT.followRedirects());
  check(polish("https://opencode.ai/inference/go/openai/v1/chat/completions","demo","sample-model",raw,"").equals("先别发，试一试。"));
  check(last.header("x-opencode-session").startsWith("ses_"));
  check(!new JSONObject(new String(payload,StandardCharsets.UTF_8)).has("reasoning_effort"));
  check(new JSONObject(new String(payload,StandardCharsets.UTF_8)).getDouble("temperature")==0.1);
  polish("https://opencode.ai/inference/go/openai/v1/chat/completions","demo","deepseek-v4.1-flash",raw,"");
  check(new JSONObject(new String(payload,StandardCharsets.UTF_8)).getString("reasoning_effort").equals("max"));
  polish("https://example.test/v1/chat/completions","demo","deepseek-v4.1-flash",raw,"");
  check(!new JSONObject(new String(payload,StandardCharsets.UTF_8)).has("reasoning_effort"));
  String go="https://opencode.ai/inference/go/openai/v1/chat/completions";
  check(Net.upgradedModel(go,Net.GO_DEEPSEEK).equals(Net.GO_QWEN));
  check(Net.upgradedModel(go,"glm-5.3-flash").equals("glm-5.3-flash"));
  check(Net.upgradedModel("https://api.deepseek.com/chat/completions",Net.GO_DEEPSEEK).equals(Net.GO_DEEPSEEK));
  check(Net.upgradedModel("https://opencode.ai.fake.example/inference/go/openai/v1/chat/completions",Net.GO_DEEPSEEK).equals(Net.GO_DEEPSEEK));
  polish(go,"demo",Net.GO_QWEN,raw,"");
  JSONObject qwen=new JSONObject(new String(payload,StandardCharsets.UTF_8));
  check(qwen.getString("model").equals(Net.GO_QWEN)&&qwen.getString("reasoning_effort").equals("xhigh"));
  polish("https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions","demo",Net.GO_QWEN,raw,"");
  check(new JSONObject(new String(payload,StandardCharsets.UTF_8)).getBoolean("enable_thinking"));
  polish("https://example.test/v1/chat/completions","demo",Net.GO_QWEN,raw,"");
  check(!new JSONObject(new String(payload,StandardCharsets.UTF_8)).has("reasoning_effort"));
  code=401;
  try{polish("https://example.test/v1/chat/completions","demo","sample-model",raw,"");throw new AssertionError();}catch(IOException expected){}
  for(int error:new int[]{401,403,404,429,503}){
   code=error;
   try { text("https://example.test/v1/audio/transcriptions","demo","whisper-1",pcm);throw new AssertionError(); }
   catch(Net.HttpError e){check(e.code==error&&VoiceErrors.api(e).contains(Integer.toString(error)));}
  }
  check(VoiceErrors.api(new java.net.UnknownHostException()).contains("域名"));
  check(VoiceErrors.api(new java.net.SocketTimeoutException()).contains("超时"));
  check(VoiceErrors.api(new JSONException("private payload")).contains("text"));
  check(!VoiceErrors.api(new JSONException("private payload")).contains("private"));
  check(VoiceErrors.offline(13).contains("中文离线语音包"));
  check(VoiceErrors.offline(9).contains("麦克风权限"));
  check(!Net.CLIENT.followSslRedirects()&&!Net.CLIENT.retryOnConnectionFailure());
  check(FAKE.connectionPool()==Net.CLIENT.connectionPool());
  check("Bearer demo".equals(last.header("Authorization")));
  final int[] retries={0};final long[] retryMs={-1};
  Net.RetryObserver observer=ms->{retries[0]++;retryMs[0]=ms;};
  String asr="https://example.test/v1/audio/transcriptions";
  response="{\"text\":\"测试稿\"}";
  code=200;calls=0;firstFailure=new SocketTimeoutException();
  check(Net.transcribe(asr,"demo","whisper-1",pcm,observer,FAKE).equals("测试稿"));
  check(calls==2&&retries[0]==1&&retryMs[0]>=100);
  retries[0]=0;calls=0;code=502;
  try{Net.transcribe(asr,"demo","whisper-1",pcm,observer,FAKE);throw new AssertionError();}
  catch(Net.HttpError e){check(e.code==502&&calls==2&&retries[0]==1);}
  for(int n:new int[]{302,400,401,403,404,429}){
   code=n;calls=0;retries[0]=0;
   try{Net.transcribe(asr,"demo","whisper-1",pcm,observer,FAKE);throw new AssertionError();}
   catch(Net.HttpError e){check(e.code==n&&calls==1&&retries[0]==0);}
  }
  code=503;until="5";calls=0;
  try{Net.transcribe(asr,"demo","whisper-1",pcm,observer,FAKE);throw new AssertionError();}
  catch(Net.HttpError e){check(e.code==503&&calls==1&&retries[0]==0);}
  code=200;until=null;calls=0;firstFailure=new javax.net.ssl.SSLHandshakeException("fake");
  try{Net.transcribe(asr,"demo","whisper-1",pcm,observer,FAKE);throw new AssertionError();}
  catch(javax.net.ssl.SSLException e){check(calls==1&&retries[0]==0);}
  calls=0;firstFailure=new InterruptedIOException("test cancellation");
  try{Net.transcribe(asr,"demo","whisper-1",pcm,observer,FAKE);throw new AssertionError();}
  catch(InterruptedIOException e){check(calls==1&&retries[0]==0);}
  Thread.currentThread().interrupt();calls=0;
  try{Net.transcribe(asr,"demo","whisper-1",pcm,observer,FAKE);throw new AssertionError();}
  catch(InterruptedIOException e){check(calls==0&&retries[0]==0);}
  finally{Thread.interrupted();}
  response=new JSONObject().put("choices",new JSONArray().put(new JSONObject().put("message",new JSONObject().put("content","先别发，试一试。")))).toString();
  firstCode=503;calls=0;
  check(polishWith(go,"demo",Net.GO_QWEN,raw,"","default",observer).equals("先别发，试一试。"));
  check(calls==2&&retries[0]==1&&priorSession.equals(last.header("x-opencode-session"))&&priorBody.equals(new String(payload,StandardCharsets.UTF_8)));
  calls=0;code=502;
  try{Net.request(asr,"demo","application/json",new byte[0],observer,FAKE,12000);throw new AssertionError();}
  catch(Net.HttpError e){check(e.code==502&&calls==1);}
  System.out.println("PASS: shared client policy, WAV/multipart, provider options, fast retry and latency, no retry on auth/redirect/429/TLS/cancellation, same Go session (mock)");
 }
}
