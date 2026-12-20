package app.douvoice.ime;
public class Latency49Smoke {
 static void check(boolean value){if(!value) throw new AssertionError();}
 public static void main(String[] args){
  int old=0,prior=0,now=0;
  String[] samples={"我我在路上","嗯嗯，我知道了","我在路上","收到","我已经到家了","现在发给你","收到，谢谢","我到了","我我到了","明天九点开会","先别发到微信"};
  for(String src:samples){
   String clean=SpeechClean.clean(src);
   boolean was=SpeechClean.ready(clean,"");
   if(was)old++;
   if(java.util.Set.of("我在路上","收到","我已经到家了","我到了").contains(src))prior++;
   int[] calls={0};
   PolishResult result=PolishResult.finish(src,true,true,"",t->{calls[0]++;return t;});
   check(result.text.equals(clean));
   if(calls[0]==0)now++;
   if(was)check(calls[0]==0);
   if(src.contains("九点")||src.contains("别发"))check(calls[0]==1);
  }
  check(now==8 && old==5);
  System.out.println("PASS local routes / 11: 046="+old+", 048 fixture="+prior+", 049="+now);
  for(String s:new String[]{"收到","嗯嗯，我知道了","先别发到微信","明天九点开会"}){
   int[] count={0};
   PolishResult.Companion.process(s,true,true,"","深度",t->{count[0]++;return t;});
   check(count[0]==1);
   check(PolishResult.finish(s,false,true,"",t->{throw new AssertionError();}).text.equals(s));
  }
  EditorWait w=new EditorWait();
  long ticket=w.arm(0,100);
  check(w.wake(12)&&!w.wake(13)&&w.claim(ticket,12)==0);
  check(w.claim(ticket,100)==-1);
  long next=w.arm(12,100);
  check(w.remaining(12)==88 && w.claim(ticket,13)==-1);
  check(w.claim(next,100)==1);
  long stale=w.arm(110,150);
  w.clear();check(!w.wake(300)&&w.claim(stale,300)==-1);
  int ticks=0;
  long t=w.arm(0,100);
  for(int ms=1;ms<=3000;ms++){
   if(w.wake(ms)||w.remaining(ms)==0){
    ticks+=w.claim(t,ms);
    check(w.claim(t,ms)==-1);
    t=w.arm(ms,100);
   }
  }
  check(ticks==30);
  check(PolishPlan.style("com.tencent.wework",false).equals(PolishPlan.style("com.tencent.mm",false)));
  System.out.println("PASS event race, cancellation, 3000 notifications, unchanged timeout, WeCom chat style");
 }
}
