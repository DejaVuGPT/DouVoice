package app.douvoice.ime;
import android.content.Context;
import android.accessibilityservice.AccessibilityService.ScreenshotResult;
final class ScreenTextBridge {
 interface Result {void finish(String value,String error);}
 static boolean available(){return false;}
 static boolean previewing(){return false;}
 static void open(Context c,String value){throw new IllegalStateException();}
 static void recognize(Context c,ScreenshotResult shot,Result result){
  shot.getHardwareBuffer().close();
  result.finish(null,"轻量版不包含截屏取字");
 }
}
