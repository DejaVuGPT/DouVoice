package app.douvoice.ime;
import java.util.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.json.*;
class RecoverySmoke{
 static void ok(boolean b){if(!b)throw new AssertionError();}
 static class Socket extends EchoSmoke{
  ByteArrayOutputStream data=new ByteArrayOutputStream();
  boolean cut;CountDownLatch first=new CountDownLatch(1);
  public boolean send(String s){
   JSONObject j=new JSONObject(s);
   if(!j.getString("type").equals("input_audio_buffer.append"))return super.send(s);
   byte[] b=Base64.getDecoder().decode(j.getString("audio"));data.write(b,0,b.length);
   if(cut)callback.onFailure(this,new java.net.SocketException("cut"),null);
   first.countDown();return !cut;
  }
  Echo stream(){
   Echo e=new Echo("demo",Echo.MODEL,"豆豆",(req,l)->{callback=l;return this;});
   e.onMessage(this,"{\"type\":\"session.created\"}");return e;
  }
 }
 public static void main(String[] args)throws Exception{
  for(int failures:new int[]{0,1,2}){
   Queue<Socket> list=new ArrayDeque<>();Socket end=new Socket();
   for(int i=0;i<failures;i++){Socket s=new Socket();s.cut=true;list.add(s);}
   list.add(end);Socket first=list.element();
   AudioSession a=new AudioSession(Echo.URL,"","","",null,()->list.remove().stream());
   byte[] b=new byte[32000];new Random(42).nextBytes(b);
   try(a){
    for(int i=0;i<b.length;i+=1600){
     a.append(Arrays.copyOfRange(b,i,i+1600),1600);
     if(i==0)ok(first.first.await(2,TimeUnit.SECONDS));
    }
    if(failures==2){
     try{a.result();throw new AssertionError();}catch(IOException expected){}
     ok(a.size==b.length&&a.result(true).equals("一二"));
    }else ok(a.result().equals("一二"));
    ok(Arrays.equals(Arrays.copyOf(b,b.length+10240),end.data.toByteArray())&&list.isEmpty());
   }
   ok(a.closed);
  }
  java.nio.file.Path temp=java.nio.file.Files.createTempDirectory("dv-long-smoke");
  try {
   List<Socket> chunks=new ArrayList<>();
   byte[] recording=new byte[AudioSession.WINDOW*2+1602];
   new Random(49).nextBytes(recording);
   try(AudioSession session=new AudioSession(Echo.URL,"","","",null,()->{
    Socket item=new Socket();chunks.add(item);return item.stream();
   },temp.toFile())){
    for(int offset=0;offset<recording.length;offset+=1600){
     byte[] frame=Arrays.copyOfRange(recording,offset,Math.min(recording.length,offset+1600));
     session.append(frame,frame.length);
    }
    ok(session.size==recording.length);
    ok(session.result().equals("一二\n一二"));
    ok(chunks.size()==2);
    ByteArrayOutputStream replay=new ByteArrayOutputStream();
    for(Socket item:chunks){
     byte[] pcm=item.data.toByteArray(); int n=pcm.length-10240;
     ok(n>0 && Arrays.equals(new byte[10240],Arrays.copyOfRange(pcm,n,pcm.length)));
     replay.write(pcm,0,n);
    }
    ok(Arrays.equals(recording,replay.toByteArray()));
   }
   try(java.util.stream.Stream<java.nio.file.Path> files=java.nio.file.Files.list(temp)){ok(files.count()==0);}
  } finally {java.nio.file.Files.delete(temp);}
  ok(!AudioSession.transientFailure(new Net.HttpError(401)));
  ok(!AudioSession.transientFailure(new Net.HttpError(429)));
  ok(AudioSession.transientFailure(new Net.HttpError(503)));
  ok(!AudioSession.transientFailure(new Echo.Rejected()));
  Socket s=new Socket();Echo e=s.stream();e.onMessage(s,"{\"type\":\"session.finished\"}");ok(e.failure!=null);e.close();
  System.out.println("PASS uninterrupted stream, disconnect, exact full replay, manual retry, early end, error classes, private spool deletion and exact 60s+ rollover");
 }
}
