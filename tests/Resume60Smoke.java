package app.douvoice.ime;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

public class Resume60Smoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
  RecoverySmoke.Socket stalled=new RecoverySmoke.Socket(){
   public boolean send(String s){return s.contains("session.finish")||super.send(s);}
  };
  RecoverySmoke.Socket replay=new RecoverySmoke.Socket();
  AtomicInteger calls=new AtomicInteger();
  byte[] b=new byte[8000];new Random(600).nextBytes(b);
  try(AudioSession a=new AudioSession(Echo.URL,"","","",null,()->{
   if(calls.incrementAndGet()>1)return replay.stream();
   Echo e=stalled.stream();
   try{var f=Echo.class.getDeclaredField("finishIdleMs");f.setAccessible(true);check(f.getLong(e)==15000L);f.setLong(e,50L);}
   catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
   return e;
  })){
   a.append(b,b.length);
   check(a.result().equals("一二")&&calls.get()==2);
   check(Arrays.equals(Arrays.copyOf(b,b.length+10240),replay.data.toByteArray()));
  }
  check(!BubbleRules.unchanged("周一","周二"));
  check(BubbleRules.unchanged("下午",new StringBuilder("下午")));
  check(BubbleRules.unchanged(null,null));
  System.out.println("PASS stalled final event -> exact replay once; same-length draft change blocked");
 }
}
