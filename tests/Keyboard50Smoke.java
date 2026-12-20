package app.douvoice.ime;
import android.view.WindowManager.LayoutParams;
public final class Keyboard50Smoke {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 public static void main(String[] args){
  int flags=CapturePolicy.FLAGS;
  check((flags&LayoutParams.FLAG_NOT_FOCUSABLE)!=0);
  check((flags&LayoutParams.FLAG_NOT_TOUCH_MODAL)!=0);
  check((flags&(LayoutParams.FLAG_NOT_TOUCHABLE|LayoutParams.FLAG_ALT_FOCUSABLE_IM))==0);
  check((CapturePolicy.SOFT_INPUT&LayoutParams.SOFT_INPUT_MASK_STATE)==LayoutParams.SOFT_INPUT_STATE_UNCHANGED);
  check((CapturePolicy.SOFT_INPUT&LayoutParams.SOFT_INPUT_MASK_ADJUST)==LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
  for(int i=0;i<32;i++)
   check(CapturePolicy.canTransfer((i&1)!=0,(i&2)!=0,(i&4)!=0,(i&8)!=0,(i&16)!=0)==(i==7));
  for(String pkg:new String[]{"com.tencent.mm","com.tencent.wework","com.tencent.mobileqq","other.editor"}){
   check(BubbleRules.target(true,true,pkg,pkg,3,3,true,true,true,2,2,2,2,-1));
   check(!BubbleRules.target(true,false,pkg,pkg,3,3,true,true,true,2,2,2,2,-1));
   check(!BubbleRules.target(true,true,pkg,pkg,3,3,true,true,true,2,2,3,3,-1));
   check(!BubbleRules.target(true,true,pkg,pkg,3,3,true,true,true,2,2,2,2,1));
   check(!BubbleRules.target(true,true,pkg,pkg,3,4,true,false,true,2,2,2,2,-1));
  }
  check(Flow.inserted(4,2,2,"甲乙语音丙丁","语音"));
  check(Flow.inserted(4,1,3,"甲语音丁","语音"));
  System.out.println("PASS overlay input flags, 32 fallback states, original editor/cursor, selection replacement, composing and target changes");
 }
}
