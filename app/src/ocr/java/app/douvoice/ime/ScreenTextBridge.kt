package app.douvoice.ime

import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.content.Context
import android.os.Build

object ScreenTextBridge {
    fun interface Result { fun finish(value: String?, error: String?) }
    @JvmStatic fun available() = Build.VERSION.SDK_INT >= 34
    @JvmStatic fun previewing() = ScreenTextActivity.previewing
    @JvmStatic fun open(context: Context, value: String) = ScreenTextActivity.open(context, value)
    @JvmStatic fun recognize(context: Context, shot: ScreenshotResult, result: Result) =
        ScreenTextActivity.recognize(context, shot, result::finish)
}
