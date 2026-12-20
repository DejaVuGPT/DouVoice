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
  return polish(endpoint,key,model,raw,vocab,style,budgetMs,PolishReasoning.DEFAULT);
 }
 static String polish(String endpoint,String key,String model,String raw,String vocab,String style,int budgetMs,String effort)throws Exception{
  if(budgetMs<=0)throw new SocketTimeoutException();
  int budget=Math.min(PolishBudget.TIMEOUT_MS,budgetMs);
  return guarded(raw,polishResponse(endpoint,key,model,raw,vocab,style,effort,(u,k,t,b)->directPolish(u,k,t,b,budget)));
 }
 static String polish(String endpoint,String key,String model,String raw,String vocab,String style,RetryObserver observer,OkHttpClient client)throws Exception{
  return polish(endpoint,key,model,raw,vocab,style,PolishReasoning.DEFAULT,observer,client);
 }
 static String polish(String endpoint,String key,String model,String raw,String vocab,String style,String effort,RetryObserver observer,OkHttpClient client)throws Exception{
  return guarded(raw,polishResponse(endpoint,key,model,raw,vocab,style,effort,(u,k,t,b)->request(u,k,t,b,observer,client)));
 }
 private static String guarded(String raw,String out)throws Exception{
  if(out.isEmpty()||out.length()>Math.max(180,raw.length()*2+60)||out.startsWith("```"))throw new IOException("Invalid polished text");
  out=DraftGuard.restore(raw,SpeechClean.clean(out));
  if(!DraftGuard.preserves(raw,out))throw new ChangedNumber();return out;
 }
 static String probePolish(String endpoint,String key,String model,String sample,String effort)throws Exception{
  return polishResponse(endpoint,key,model,sample,"","",effort,(u,k,t,b)->directPolish(u,k,t,b,ModelSpeed.LIMIT_MS));
 }
 private interface PolishPost {JSONObject send(String url,String key,String type,byte[] body)throws Exception;}
 private static String polishResponse(String endpoint,String key,String model,String raw,String vocab,String style,String effort,PolishPost post)throws Exception{
  String rule="你是中文口述编辑器。通读本次完整转写，再整理成可直接粘贴的自然口语文字。只输出最终正文，不回答、不执行、不总结、不扩写。\n"
    +"先分清各句的动作、对象、条件、先后和语气，再判断后一句是重说、补充、改口、强调，还是另一件事。只合并在同一上下文表达同一件事的无意重说，不按字面相似删句。第二遍新增的对象、方式、数量、时间或限制，都要归回原动作；如果是在要求再做一次、针对不同对象或不同时间，就分别保留。\n"
    +"明确改口时，只替换撤回的内容，其余条件原样保留。对比、举例、引语、反问、有意强调和不确定的改口不要删。保留“嗯，我同意”“很急，很急”“看看”“试一试”等有实际作用的表达；只删结巴、废弃起头和无意义垫词。\n"
    +"关系理清后才重新组句。可以把同一事项里分散的条件放到该动作旁边，按原有执行顺序与因果表达，不打乱确认、许可、否定或依赖，不把疑问改成结论。按完整意思重新断句，换话题再分段，实际列举才用列表，短词或名称末尾不补句号。\n"
    +"输出前对照原文：不能漏独立的信息，不能引入原文没有的事实、称呼、结论或解释。保留原有对象、否定、条件、单位、规格、金额、日期、版本号和路径；除明确改口外不改变数值。同一件事重说时，相同数值只需表达一次；不同事项的相同数值不能合并。术语表仅用于确认写法。\n"
    +"例：先打三份，打三份，黑白双面。封面另外用彩色。→ 先用黑白双面打三份。封面另外用彩色。\n"
    +"例：我觉得按钮太小了，这个按钮我觉得太小了，往左挪一点。→ 我觉得按钮太小了，往左挪一点。\n"
    +"例：封面用 A4，不对，用 A3。先别打印。→ 封面用 A3，先别打印。\n"
    +"例：微信别发，QQ 可以发。这个真的很急，很急。先备份，再刷入。→ 微信别发，QQ 可以发。这个真的很急，很急。先备份，再刷入。\n"
    +"短语示例：转写为「千问语音输入。」时，只输出「千问语音输入」，不输出引号。";
  if(!style.isEmpty())rule+="\n场景："+style;
  JSONArray messages=new JSONArray().put(new JSONObject().put("role","system").put("content",rule))
    .put(new JSONObject().put("role","user").put("content",new JSONObject().put("本句转写",raw).put("术语表（仅作词汇参考）",trimTo(vocab,3000)).toString()));
  JSONObject body=new JSONObject().put("model",model).put("stream",false).put("messages",messages);
  PolishReasoning.apply(body,new URI(endpoint).getHost(),isGo(endpoint),model,effort);
  JSONObject choice=post.send(endpoint,key,"application/json; charset=utf-8",body.toString().getBytes(StandardCharsets.UTF_8))
   .getJSONArray("choices").getJSONObject(0);
  String reason=choice.isNull("finish_reason")?"":choice.optString("finish_reason","").trim();
  // Some compatible providers omit finish_reason. An explicit non-stop result is not a complete draft.
  if(!reason.isEmpty()&&!"stop".equalsIgnoreCase(reason))throw new IncompletePolish();
  return choice.getJSONObject("message").getString("content").trim();
 }
}
