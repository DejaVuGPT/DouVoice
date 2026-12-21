package app.douvoice.ime;
import java.util.*;
public class Upgrade46Smoke {
 static void test(boolean x){if(!x)throw new AssertionError();}
 public static void main(String[] args) {
  HashMap<String,Object> p=new HashMap<>();
  p.put("model","first"); p.put("cloud",true); p.put("ak","mock");
  SessionConfig s=new SessionConfig(p);
  p.put("model","second");p.put("cloud",false);p.put("ak","changed");
  test(s.getString("model","").equals("first")&&s.getBoolean("cloud",false)&&s.getString("ak","").equals("mock"));
  test(new SessionConfig(p).getString("model","").equals("second"));
  test(!BubbleRules.waitForTap(false,true)&&!BubbleRules.waitForTap(true,false)&&BubbleRules.waitForTap(true,true));
  test(BubbleRules.waitForEditor(true,false,0,29)&&BubbleRules.waitForEditor(true,false,3,32));
  test(!BubbleRules.waitForEditor(false,false,0,2)&&!BubbleRules.waitForEditor(true,true,2,5));
  test(!BubbleRules.waitForEditor(true,false,15,18)&&!BubbleRules.waitForEditor(true,false,4,40));
  test(BubbleRules.verifyAgain(true,true,0)&&!BubbleRules.verifyAgain(true,true,1)&&!BubbleRules.verifyAgain(true,false,0));
  // Echo minCharsToPolish = 4: shorter text is output as transcribed, without a request.
  for(String x:new String[]{"已收到","好的","收到。"})
   test(EchoPolish.run(x,true,true,null,null,new EchoPolisher.Settings("demo"),new PolishCall(null),(b,c)->{throw new AssertionError();}).text.equals(x));
  test(DraftGuard.restore("一百二十三元","123元").equals("一百二十三元"));
  test(DraftGuard.restore("二千零五份","2005份").equals("二千零五份"));
  test(!DraftGuard.preserves("三百五元",DraftGuard.restore("三百五元","350元")));
  test(!DraftGuard.preserves("先别发 beta.apk","先别发 test.apk"));
  test(!DraftGuard.preserves("预算三百元，先别发布","预算三百元，发布"));
  test(!DraftGuard.preserves("0.1.46","0.1.45"));
  String log=VoiceJournal.report("0\t31\t悬浮球\tCONNECT\tCOMPLETED\t0\t12\n0\t31\t悬浮球\tRESPONSE_WAIT\tCOMPLETED\t0\t340","0.1.46");
  test(log.contains("12 ms")&&log.contains("340 ms")&&log.contains("发送至响应头"));
  System.out.println("PASS settings isolation, gestures, delayed editor, readback, phrase routing, quantity and filename guards, stage timing");
 }
}
