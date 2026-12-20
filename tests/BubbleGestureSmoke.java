package app.douvoice.ime;
import static app.douvoice.ime.BubbleGesture.Outcome.*;
public final class BubbleGestureSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  BubbleGesture g=new BubbleGesture();
  g.start(100);check(g.timer(3099)==NONE&&g.release(3099,true)==TAP);
  g.start(100);check(g.deadline()==3100&&g.fraction(1600)==.5f);
  check(g.timer(3100)==RECORD&&g.timer(3400)==NONE&&g.release(3500,true)==NONE);
  g.start(500);g.cancel();check(g.timer(6000)==NONE&&g.release(6000,true)==NONE);
  g.start(1000);check(g.release(4000,true)==RECORD&&g.timer(4200)==NONE);
  g.start(100);check(g.release(6100,false)==NONE);
  g.start(100);check(g.release(102,true)==TAP&&!g.pending());
  System.out.println("PASS single tap, 3-second hold, move/cancel suppression, no double trigger");
 }
}
