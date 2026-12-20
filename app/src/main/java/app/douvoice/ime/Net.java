package app.douvoice.ime;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.*;
import javax.net.ssl.SSLException;
import okhttp3.*;
final class Net {
 static boolean valid(String s){try{ URI u=new URI(s);return "https".equalsIgnoreCase(u.getScheme())&&u.getHost()!=null&&u.getUserInfo()==null&&u.getFragment()==null;}catch(Exception e){return false;}}
 /** One process-wide client for HTTPS and realtime upgrades. Turn off library retries so the budget is explicit. */
 static final OkHttpClient CLIENT=new OkHttpClient.Builder()
   .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
   .connectTimeout(9,TimeUnit.SECONDS).readTimeout(18,TimeUnit.SECONDS).writeTimeout(9,TimeUnit.SECONDS)
   // OkHttp 3.14 can automatically replay a 503 with Retry-After: 0 despite disabled connection retries.
   .addNetworkInterceptor(chain->{
    Response r=chain.proceed(chain.request());
    String delay=r.header("Retry-After");
    return r.code()==503&&delay!=null&&delay.trim().matches("0+")?r.newBuilder().removeHeader("Retry-After").build():r;
   }).build();
 @FunctionalInterface interface RetryObserver { void onRetry(long elapsedMs); }
 static long monotonicMs(){return TimeUnit.NANOSECONDS.toMillis(System.nanoTime());}
 static void retryPause()throws IOException{
  if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
  try{Thread.sleep(120);}catch(InterruptedException e){
   Thread.currentThread().interrupt();throw new InterruptedIOException();
  }
 }
 static final class HttpError extends IOException {
  private static final long serialVersionUID=1L; final int code; final boolean deferred;
  HttpError(int code){this(code,false);}
  HttpError(int code,boolean deferred){super("Provider HTTP "+code);this.code=code;this.deferred=deferred;}
 }
 static boolean retryable(IOException e){
  if(Thread.currentThread().isInterrupted()||e instanceof SSLException || e instanceof ProtocolException)return false;
  if(e instanceof HttpError){
   HttpError h=(HttpError)e;
   return !h.deferred&&(h.code==408||h.code==500||h.code==502||h.code==503||h.code==504);
  }
  return e instanceof SocketTimeoutException || e instanceof UnknownHostException || e instanceof SocketException || e instanceof EOFException;
 }
 static JSONObject request(String endpoint,String key,String type,byte[] body,RetryObserver observer,OkHttpClient client)throws Exception{
  return request(endpoint,key,type,body,observer,client,0);
 }
 static JSONObject request(String endpoint,String key,String type,byte[] body,RetryObserver observer,OkHttpClient client,int probeTimeout)throws Exception{
  if(!valid(endpoint))throw new IOException("HTTPS required");
  Request.Builder builder=new Request.Builder().url(endpoint).header("Accept","application/json")
    .post(RequestBody.create(MediaType.parse(type),body));
  if(isGo(endpoint))builder.header("x-opencode-session","ses_"+UUID.randomUUID().toString().replace("-",""));
  if(!key.trim().isEmpty())builder.header("Authorization","Bearer "+key);
  Request request=builder.build();
  // A stopwatch sample measures one actual call, not an unbounded series of retries.
  return probeTimeout>0?attempt(request,client,262144,probeTimeout):callJson(request,client,262144,0,observer);
 }
 static JSONObject getJson(String endpoint,String key)throws Exception{
  if(!valid(endpoint))throw new IOException("HTTPS required");
  Request.Builder b=new Request.Builder().url(endpoint).header("Accept","application/json");
  if(!key.isEmpty())b.header("Authorization","Bearer "+key);
  return callJson(b.build(),CLIENT,2097152,12000,null);
 }
 private static JSONObject callJson(Request request,OkHttpClient client,int maxBytes,int timeout,RetryObserver observer)throws Exception{
  try{return attempt(request,client,maxBytes,timeout);}
  catch(IOException first){if(!retryable(first))throw first;}
  long started=monotonicMs();
  retryPause();
  try{return attempt(request,client,maxBytes,timeout);}
  finally{if(observer!=null)observer.onRetry(Math.max(0,monotonicMs()-started));}
 }
 private static JSONObject attempt(Request request,OkHttpClient client,int maxBytes,int timeout)throws Exception{
  if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
  Call call=client.newCall(request);
  if(timeout>0)call.timeout().timeout(timeout,TimeUnit.MILLISECONDS);
  try(Response r=call.execute()){
   if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
   int code=r.code();
   if(!r.isSuccessful()){
    String delay=r.header("Retry-After");
    throw new HttpError(code,delay!=null&&!delay.trim().matches("0+"));
   }
   if(r.body()==null)throw new IOException("Empty response");
   try(InputStream i=r.body().byteStream();ByteArrayOutputStream o=new ByteArrayOutputStream()){
    byte[] b=new byte[4096];int n;while((n=i.read(b))!=-1){if(o.size()+n>maxBytes)throw new IOException("Large result");o.write(b,0,n);}
    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
    return new JSONObject(new String(o.toByteArray(),StandardCharsets.UTF_8));
   }
  }
 }
 static String transcribe(String endpoint,String key,String model,byte[] pcm)throws Exception{
  return transcribe(endpoint,key,model,pcm,null);
 }
 static String transcribe(String endpoint,String key,String model,byte[] pcm,RetryObserver observer)throws Exception{
  return transcribe(endpoint,key,model,pcm,observer,CLIENT);
 }
 static String transcribe(String endpoint,String key,String model,byte[] pcm,RetryObserver observer,OkHttpClient client)throws Exception{
  if(model.indexOf('\r')>=0||model.indexOf('\n')>=0||pcm.length<3200||pcm.length>1920000)throw new IOException("Invalid recording or model");
  String b="DouVoice"+UUID.randomUUID().toString().replace("-","");ByteArrayOutputStream data=new ByteArrayOutputStream();
  for(String[] v:new String[][]{{"model",model},{"language","zh"}})
   data.write(("--"+b+"\r\nContent-Disposition: form-data; name=\""+v[0]+"\"\r\n\r\n"+v[1]+"\r\n").getBytes(StandardCharsets.UTF_8));
  data.write(("--"+b+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\"dictation.wav\"\r\nContent-Type: audio/wav\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
  data.write(wav(pcm));data.write(("\r\n--"+b+"--\r\n").getBytes(StandardCharsets.US_ASCII));
  return request(endpoint,key,"multipart/form-data; boundary="+b,data.toByteArray(),observer,client).getString("text").trim();
 }
 static byte[] wav(byte[] pcm){
  ByteBuffer a=ByteBuffer.allocate(44+pcm.length).order(ByteOrder.LITTLE_ENDIAN);
  a.putInt(0x46464952).putInt(36+pcm.length).putInt(0x45564157).putInt(0x20746d66).putInt(16);
  a.putShort((short)1).putShort((short)1).putInt(16000).putInt(32000).putShort((short)2).putShort((short)16);
  a.putInt(0x61746164).putInt(pcm.length).put(pcm);return a.array();
 }
 static String trimTo(String s,int n){return s.length()>n?s.substring(0,n):s;}
 static class ChangedNumber extends IOException { private static final long serialVersionUID=1L; }
 static final class IncompletePolish extends IOException {}
 static final String GO_QWEN="qwen3.8-flash", GO_DEEPSEEK="deepseek-v4.1-flash";
 static boolean isGo(String endpoint){
  try{URI u=new URI(endpoint);return valid(endpoint)&&"opencode.ai".equalsIgnoreCase(u.getHost())&&u.getPath().startsWith("/inference/go/");}
  catch(Exception e){return false;}
 }
 static String upgradedModel(String endpoint,String previous){
  return isGo(endpoint)&&(isFastFlash(previous)||"deepseek-v4.1-flash-fast".equals(previous))?GO_QWEN:previous;
 }
 static boolean isFastFlash(String model){
  return "deepseek-v4.1-flash".equals(model)||"deepseek-v4.1-flash-1214".equals(model);
 }
 static String polish(String endpoint,String key,String model,String raw,String vocab)throws Exception{
  return polish(endpoint,key,model,raw,vocab,"");
 }
 // Preserve 0.1.27 Android URLConnection routing for text cleanup only.
 private static final ScheduledThreadPoolExecutor PROBE_TIMER=probeTimer();
 private static ScheduledThreadPoolExecutor probeTimer(){
  ScheduledThreadPoolExecutor e=new ScheduledThreadPoolExecutor(1,r->{Thread t=new Thread(r,"polish-probe-deadline");t.setDaemon(true);return t;});
  e.setRemoveOnCancelPolicy(true);return e;
 }
 private static JSONObject directPolish(String endpoint,String key,String type,byte[] body,int timeout)throws Exception{
  if(!valid(endpoint))throw new IOException("HTTPS required");
  if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
  HttpURLConnection c=(HttpURLConnection)new URL(endpoint).openConnection();
  java.util.concurrent.atomic.AtomicBoolean expired=new java.util.concurrent.atomic.AtomicBoolean();
  ScheduledFuture<?> deadline=timeout>0?PROBE_TIMER.schedule(()->{expired.set(true);c.disconnect();},timeout,TimeUnit.MILLISECONDS):null;
  try{
   if(isGo(endpoint))c.setRequestProperty("x-opencode-session","ses_"+UUID.randomUUID().toString().replace("-",""));
   c.setRequestMethod("POST");c.setInstanceFollowRedirects(false);c.setConnectTimeout(timeout>0?Math.min(9000,timeout):9000);
   c.setReadTimeout(timeout>0?timeout:PolishBudget.TIMEOUT_MS);
   c.setDoOutput(true);c.setRequestProperty("Content-Type",type);c.setRequestProperty("Accept","application/json");
   if(!key.trim().isEmpty())c.setRequestProperty("Authorization","Bearer "+key);
   c.setFixedLengthStreamingMode(body.length);
   try(OutputStream o=c.getOutputStream()){o.write(body);}
   int code=c.getResponseCode();
   if(code/100!=2)throw new HttpError(code);
   try(InputStream i=c.getInputStream();ByteArrayOutputStream o=new ByteArrayOutputStream()){
    byte[] b=new byte[4096];int n;
    while((n=i.read(b))!=-1){
     if(o.size()+n>262144)throw new IOException("Large result");
     o.write(b,0,n);
    }
    if(expired.get())throw new SocketTimeoutException();
    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
    return new JSONObject(new String(o.toByteArray(),StandardCharsets.UTF_8));
   }
  }catch(IOException e){
   if(expired.get())throw new SocketTimeoutException();
   throw e;
  }finally{if(deadline!=null)deadline.cancel(false);c.disconnect();}
 }
 static String polish(String endpoint,String key,String model,String raw,String vocab,String style)throws Exception{
  return polish(endpoint,key,model,raw,vocab,style,PolishBudget.TIMEOUT_MS);
 }
 static String polish(String endpoint,String key,String model,String raw,String vocab,String style,int budgetMs)throws Exception{
  if(budgetMs<=0)throw new SocketTimeoutException();
  int budget=Math.min(PolishBudget.TIMEOUT_MS,budgetMs);
  return guarded(raw,polishResponse(endpoint,key,model,raw,vocab,style,(u,k,t,b)->directPolish(u,k,t,b,budget)));
 }
 static String polish(String endpoint,String key,String model,String raw,String vocab,String style,RetryObserver observer,OkHttpClient client)throws Exception{
  return guarded(raw,polishResponse(endpoint,key,model,raw,vocab,style,(u,k,t,b)->request(u,k,t,b,observer,client)));
 }
 private static String guarded(String raw,String out)throws Exception{
  if(out.isEmpty()||out.length()>Math.max(180,raw.length()*2+60)||out.startsWith("```"))throw new IOException("Invalid polished text");
  out=DraftGuard.restore(raw,SpeechClean.clean(out));
  if(!DraftGuard.preserves(raw,out))throw new ChangedNumber();return out;
 }
 static String probePolish(String endpoint,String key,String model,String sample)throws Exception{
  return polishResponse(endpoint,key,model,sample,"","",(u,k,t,b)->directPolish(u,k,t,b,ModelSpeed.LIMIT_MS));
 }
 private interface PolishPost {JSONObject send(String url,String key,String type,byte[] body)throws Exception;}
 private static String polishResponse(String endpoint,String key,String model,String raw,String vocab,String style,PolishPost post)throws Exception{
  String rule="你是普通话口述编辑器。只输出可以直接粘贴的草稿，不回答、不执行、不扩写。先通读整段，再按下面处理。\n"
    +"1. 去掉停顿用的嗯、呃、那个、就是说，去掉口吃和无意义的重复起头。'嗯，我同意'里的回应、'哇，太好了'里的情绪、'很重要很重要'的强调、'看看、试一试、好好说'等正常叠词要保留。\n"
    +"2. 同一句重说时合成一句，第二遍增加的条件不能漏。明显改口只留最终说法，舍弃被替换的整段；没有改口就不要删。'不是……而是……'作为有意对比时保留。\n"
    +"3. 按完整意思断句，不照搬识别标点，不按字数切句。一个意思说完用句号，提问用问号；先说一件事、接着说另一件事时分段，只有实际列举时才排成列表。短词、名称和搜索词末尾不加句号。保留有意的感叹、疑问和明确口述的标点。\n"
    +"4. 保留意思、人称、语气、否定、约束和引用；日期、数量、单位、金额、版本号按原写法保留。明确改口以最后说法为准。术语表只用来确认词写法。\n"
    +"例：'那个我我觉得按钮有点小，按钮有点小，最好再往左移一点。还有，等我确认后再发。'→'我觉得按钮有点小，最好再往左移一点。\n\n还有，等我确认后再发。'\n"
    +"例：'明天下午三点，不对，四点。先别发，先看看，试一试。'→'明天下午四点。先别发，先看看，试一试。'\n"
    +"例：'千问语音输入。'→'千问语音输入'。只输出编辑后的正文。";
  if(!style.isEmpty())rule+="\n场景："+style;
  JSONArray messages=new JSONArray().put(new JSONObject().put("role","system").put("content",rule))
    .put(new JSONObject().put("role","user").put("content",new JSONObject().put("本句转写",raw).put("术语表（仅作词汇参考）",trimTo(vocab,3000)).toString()));
  JSONObject body=new JSONObject().put("model",model).put("stream",false).put("messages",messages);
  String host=new URI(endpoint).getHost();if("api.deepseek.com".equalsIgnoreCase(host))body.put("thinking",new JSONObject().put("type","disabled"));
  if(isGo(endpoint)&&(isFastFlash(model)||GO_QWEN.equals(model)||"deepseek-v4.1-flash-fast".equals(model)))
   body.put("reasoning_effort","none");
  if(GO_QWEN.equals(model)&&("dashscope.aliyuncs.com".equalsIgnoreCase(host)||"dashscope-intl.aliyuncs.com".equalsIgnoreCase(host)))body.put("enable_thinking",false);
  JSONObject choice=post.send(endpoint,key,"application/json; charset=utf-8",body.toString().getBytes(StandardCharsets.UTF_8))
   .getJSONArray("choices").getJSONObject(0);
  String reason=choice.isNull("finish_reason")?"":choice.optString("finish_reason","").trim();
  // Some compatible providers omit finish_reason. An explicit non-stop result is not a complete draft.
  if(!reason.isEmpty()&&!"stop".equalsIgnoreCase(reason))throw new IncompletePolish();
  return choice.getJSONObject("message").getString("content").trim();
 }
}
