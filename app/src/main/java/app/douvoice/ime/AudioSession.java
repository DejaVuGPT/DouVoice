package app.douvoice.ime;

import android.content.SharedPreferences;
import java.util.Arrays;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Single PCM writer. Only the sender touches the streaming protocol. */
final class AudioSession implements AutoCloseable {
 interface Factory { Echo open(); }
 final String url,key,model;
 final Factory factory;
 final byte[] pcm=new byte[1920000];
 final ExecutorService sender=Executors.newSingleThreadExecutor();
 final AtomicBoolean queued=new AtomicBoolean();
 final Consumer<String> preview;
 volatile int size;
 volatile Echo echo;
 volatile boolean closed;
 volatile Exception interrupted;
 volatile Net.RetryObserver retryObserver;

 AudioSession(SharedPreferences p){this(p,null);}
 AudioSession(SharedPreferences p,Consumer<String> preview){
  this(p.getString("asr",Setup.WH),p.getString("ak",""),p.getString("am","whisper-1"),p.getString("vocab",""),preview,null);
 }
 AudioSession(String url,String key,String model,String words,Consumer<String> preview,Factory fake){
  this.url=url;this.key=key;this.model=model;this.preview=preview;
  factory=fake!=null?fake:()->new Echo(key,model,words);
 }
 private Echo open()throws IOException{
  if(closed)throw new InterruptedIOException();
  Echo stream=factory.open();
  echo=stream;
  if(closed){stream.close();throw new InterruptedIOException();}
  stream.preview=preview;return stream;
 }
 void append(int count){
  if(closed)return;
  size+=count;
  if(Echo.URL.equals(url)&&interrupted==null&&queued.compareAndSet(false,true)){
   try{sender.execute(()->{
    try{
     if(closed||interrupted!=null)return;
     Echo stream=echo==null?open():echo;
     stream.flush(pcm,size,false);
    }catch(Exception e){interrupted=e;drop();}
    finally{queued.set(false);}
   });}catch(RejectedExecutionException ignored){queued.set(false);}
  }
 }
 boolean offline(){Echo e=echo;return interrupted!=null||(e!=null&&e.failure!=null);}
 static boolean transientFailure(Exception ex){
  if(ex instanceof Net.HttpError)return Net.retryable((Net.HttpError)ex);
  return ex instanceof IOException&&!(ex instanceof InterruptedIOException&&!(ex instanceof java.net.SocketTimeoutException))&&!(ex instanceof javax.net.ssl.SSLException)&&!(ex instanceof Echo.Rejected)&&!(ex instanceof java.net.ProtocolException);
 }
 void drop(){Echo e=echo;echo=null;if(e!=null)e.close();}
 private String complete(boolean manual)throws Exception{
  if(closed)throw new InterruptedIOException();
  if(!Echo.URL.equals(url))return Net.transcribe(url,key,model,Arrays.copyOf(pcm,size),retryObserver);
  long retryAt=0;
  for(int i=0;;i++){
   try{
    if(interrupted!=null)throw interrupted;
    Echo s=echo==null?open():echo;
    return s.finish(pcm,size);
   }catch(Exception ex){
    if(closed||manual||i>=1||Thread.currentThread().isInterrupted()||!transientFailure(ex))throw ex;
    retryAt=Net.monotonicMs();
    Net.retryPause();
   }finally{drop();interrupted=null;
    Net.RetryObserver observer=retryObserver;
    if(i==1&&observer!=null)observer.onRetry(Math.max(0,Net.monotonicMs()-retryAt));
   }
  }
 }
 String result()throws Exception{return result(false);}
 String result(boolean manual)throws Exception{
  Future<String> task=sender.submit(()->complete(manual));
  try{return task.get(30,TimeUnit.SECONDS);}
  catch(TimeoutException timeout){
   task.cancel(true);drop();throw new java.net.SocketTimeoutException();
  }catch(ExecutionException e){if(e.getCause() instanceof Exception)throw (Exception)e.getCause();throw e;}
 }
 public void close(){closed=true;sender.shutdownNow();drop();Arrays.fill(pcm,(byte)0);}
}
