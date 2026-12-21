package app.douvoice.ime;
import java.net.*;
import java.io.*;
import java.util.concurrent.*;
import javax.net.ssl.SSLException;
import java.nio.charset.StandardCharsets;
public class Transport46Smoke {
 static int opens,bodies,mode;
 static CountDownLatch waiting=new CountDownLatch(1), released=new CountDownLatch(1);
 static void check(boolean x){if(!x)throw new AssertionError();}
 static class Mock extends HttpURLConnection {
  Mock(URL u){super(u);opens++;}
  public void connect(){} public boolean usingProxy(){return false;}
  public void disconnect(){if(mode==5)released.countDown();}
  public OutputStream getOutputStream() throws IOException{
   if(mode==1&&opens==1||mode==2)throw new ConnectException();
   if(mode==3)throw new SSLException("test");
   bodies++;return new ByteArrayOutputStream();
  }
  public int getResponseCode() throws IOException{
   if(mode==4)throw new SocketTimeoutException();
   if(mode==5){waiting.countDown();try{check(released.await(2,TimeUnit.SECONDS));}catch(InterruptedException e){throw new IOException();}throw new SocketException();}
   return 200;
  }
  public InputStream getInputStream(){return new ByteArrayInputStream("{\"choices\":[{\"message\":{\"content\":\"请检查文件。\"}}]}".getBytes(StandardCharsets.UTF_8));}
 }
 static void run(PolishCall call)throws Exception{Net.streamPolish("https://example.invalid/chat","mock",new org.json.JSONObject().put("model","demo"),call,5000);}
 public static void main(String[] args)throws Exception{
  URL.setURLStreamHandlerFactory(p->p.equals("https")?new URLStreamHandler(){protected URLConnection openConnection(URL u){return new Mock(u);}}:null);
  mode=1;run(new PolishCall());check(opens==2&&bodies==1);
  for(mode=2;mode<=4;mode++){
   opens=bodies=0;
   try{run(new PolishCall());throw new AssertionError();}catch(IOException ok){}
   check(opens==(mode==2?2:1)&&bodies==(mode==4?1:0));
  }
  check(!PolishCall.retryBeforeWrite(new ConnectException(),false,0,300));
  mode=5;opens=bodies=0;PolishCall call=new PolishCall();
  FutureTask<Boolean> result=new FutureTask<>(()->{try{run(call);return false;}catch(InterruptedIOException ok){return true;}});
  new Thread(result).start();check(waiting.await(2,TimeUnit.SECONDS));call.cancel();
  check(result.get(3,TimeUnit.SECONDS)&&opens==1&&bodies==1);
  try{run(call);throw new AssertionError();}catch(InterruptedIOException ok){}
  check(opens==1);
  System.out.println("PASS simulated connection retry, budget, SSL failure, no replay after submission, active and preflight cancellation");
 }
}
