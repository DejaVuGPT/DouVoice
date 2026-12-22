package app.douvoice.ime

import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.content.Context

@Suppress("UNUSED_PARAMETER")
object ScreenTextBridge {
    fun interface Result { fun finish(value: String?, error: String?) }
    @JvmStatic fun available() = false
    @JvmStatic fun previewing() = false
    @JvmStatic fun open(context: Context, value: String): Unit = throw IllegalStateException()
    @JvmStatic fun recognize(context: Context, shot: ScreenshotResult, result: Result) {
        if(android.os.Build.VERSION.SDK_INT>=30) shot.hardwareBuffer.close()
        result.finish(null, "轻量版不包含截屏取字")
    }
}
