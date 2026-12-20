package app.douvoice.ime;
import android.content.Context;
import android.accessibilityservice.AccessibilityService.ScreenshotResult;
final class ScreenTextBridge {
 interface Result {void finish(String value,String error);}
 static boolean available(){return android.os.Build.VERSION.SDK_INT>=34;}
 static boolean previewing(){return ScreenTextActivity.previewing;}
 static void open(Context c,String value){ScreenTextActivity.open(c,value);}
 static void recognize(Context c,ScreenshotResult shot,Result result){
  ScreenTextActivity.recognize(c,shot,result::finish);
 }
}
