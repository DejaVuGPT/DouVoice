package app.douvoice.ime;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;

/** Uses a fixed, synthetic test utterance. Never uses the microphone, vocabulary or a draft. */
final class ModelSpeed {
 static final String POLISH_SAMPLE="那个我我想测试一下中文润色，先说周二，不对，是周三，请先别发送。";
 static final int MIN_PCM=3200, MAX_PCM=160000, LIMIT_MS=12000;
 interface Probe { String run() throws Exception; }
 static final class Empty extends IOException { private static final long serialVersionUID=1L; }
 static boolean validKey(String key){return key!=null&&key.matches("[!-~]+");}
 static boolean validModel(String model){return model!=null&&!model.trim().isEmpty()&&model.length()<=160&&!model.matches("(?s).*\\p{Cntrl}.*");}
 static boolean validAsr(String url,String key,String model){
  return validKey(key)&&validModel(model)&&Echo.valid(url,model,key);
 }
 static boolean validPolish(String url,String key,String model){
  return validKey(key)&&validModel(model)&&Net.valid(url);
 }
 static byte[] readSample(InputStream in)throws IOException{
  try(InputStream source=in;ByteArrayOutputStream data=new ByteArrayOutputStream()){
   byte[] buffer=new byte[4096];int read;
   while((read=source.read(buffer))!=-1){
    if(data.size()+read>MAX_PCM)throw new IOException("Invalid test audio");
    data.write(buffer,0,read);
   }
   byte[] pcm=data.toByteArray();
   if(pcm.length<MIN_PCM||pcm.length%2!=0)throw new IOException("Invalid test audio");
   return pcm;
  }
 }
 static long run(Probe probe)throws Exception{
  long begin=System.nanoTime();
  String output=probe.run();
  long elapsed=TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-begin);
  if(output==null||output.trim().isEmpty())throw new Empty();
  return elapsed;
 }
 static long asr(String url,String key,String model,byte[] pcm)throws Exception{
  if(Echo.URL.equals(url))return run(()->{
   try(Echo connection=new Echo(key,model,"")){return connection.finish(pcm,pcm.length);}
  });
  return run(()->Net.transcribe(url,key,model,pcm));
 }
 static long polish(String url,String key,String model)throws Exception{
  return polish(url,key,model,PolishReasoning.DEFAULT);
 }
 static long polish(String url,String key,String model,String effort)throws Exception{
  return run(()->Net.probePolish(url,key,model,POLISH_SAMPLE,effort));
 }
 static String failure(Exception e,boolean audio){
  if(e instanceof Empty)return "服务未返回有效文字";
  if(e instanceof Net.ChangedNumber)return "模型有响应，但结果未通过语义校验";
  if(e instanceof Net.HttpError){
   int code=((Net.HttpError)e).code;
   if(code==400)return "接口拒绝这个模型或请求参数（HTTP 400）";
   if(code==401||code==403)return "Key 或权限有误（HTTP "+code+"）";
   if(code==404)return "接口或模型不存在（HTTP 404）";
   if(code==429)return "限流或额度不足（HTTP 429）";
   return "请求失败（HTTP "+code+"）";
  }
  if(e instanceof java.io.InterruptedIOException)return "等待模型响应超时";
  if(e instanceof java.net.UnknownHostException)return "无法解析接口域名";
  if(e instanceof java.net.ConnectException)return "无法连接润色或转写接口";
  if(e instanceof java.net.SocketException)return "与接口的连接中断";
  if(e instanceof Echo.Rejected)return "实时转写服务拒绝请求，请检查模型、权限和额度";
  if(e instanceof javax.net.ssl.SSLException)return "安全连接失败，请检查网络和接口证书";
  if(e instanceof org.json.JSONException)return audio?"转写接口未按约定返回文字":"润色接口未按约定返回文字";
  return "无法完成请求，请检查网络和接口配置";
 }
}
