package app.douvoice.ime;
public final class ScreenTapSmoke{
 static void check(boolean state){if(!state)throw new AssertionError();}
 public static void main(String[] args){
  ScreenTap tap=new ScreenTap();
  tap.start(1000,7);check(tap.takeSingle()==7&&tap.takeSingle()<0);
  tap.start(1000,7);check(tap.takeSecond(1299,7)&&tap.takeSingle()<0);
  tap.start(1000,7);check(!tap.takeSecond(1300,7)&&tap.takeSingle()<0);
  tap.start(1000,7);check(!tap.takeSecond(1150,8)&&tap.takeSingle()<0);
  tap.start(1000,7);tap.cancel();check(!tap.takeSecond(1150,7));
  check(ScreenTap.quick(1100,1170)&&!ScreenTap.quick(1100,4100));
  BubbleGesture hold=new BubbleGesture();hold.start(1100);
  check(hold.timer(4100)==BubbleGesture.Outcome.RECORD);
  check(hold.release(4101,true)==BubbleGesture.Outcome.NONE);
  System.out.println("PASS one tap, double tap, invalid window, cancellation, and recording does not double-trigger");
 }
}
