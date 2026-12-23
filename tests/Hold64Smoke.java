package app.douvoice.ime;
import java.util.Map;
public class Hold64Smoke {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 public static void main(String[] a){
  check(HoldActions.choose(true,true,-21,0,20)==HoldActions.Action.TRANSLATE);
  check(HoldActions.choose(true,true,21,0,20)==HoldActions.Action.RECORD);
  check(HoldActions.choose(true,true,0,0,20)==HoldActions.Action.NONE);
  check(HoldActions.choose(true,true,40,41,20)==HoldActions.Action.NONE);
  check(HoldActions.choose(true,false,0,0,20)==HoldActions.Action.TRANSLATE);
  check(HoldActions.choose(false,true,0,0,20)==HoldActions.Action.RECORD);
  check(HoldActions.choose(false,false,-90,0,20)==HoldActions.Action.NONE);
  BubbleGesture g=new BubbleGesture();g.start(100);
  check(g.release(3099,true)==BubbleGesture.Outcome.TAP);
  g.start(100);check(g.release(3100,true)==BubbleGesture.Outcome.RECORD);
  g.start(100);g.cancel();check(g.release(4000,true)==BubbleGesture.Outcome.NONE);
  Map<String,Object> m=Map.of("clean",true,Translate.PREF,true);
  check(new SessionConfig(m).getEnglish());
  check(!new SessionConfig(m,false).getEnglish());
  check(new SessionConfig(Map.of("clean",false),true).getEnglish());
  check(!new SessionConfig(Map.of("clean",false),true).getConfigured());
  check(Preview64Rules.canPin(0) && Preview64Rules.canPin(1) && !Preview64Rules.canPin(2));
  check(!Preview64Rules.canExpand(false,40,40));
  check(Preview64Rules.canExpand(true,40,40));
  check(Preview64Rules.canExpand(false,41,40));
  System.out.println("PASS preview overflow and capacity, directional hold, independent toggle combinations, three-second boundary, per-run output mode");
 }
}
