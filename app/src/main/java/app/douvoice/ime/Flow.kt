package app.douvoice.ime

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

object Flow {
    /** Settings key of the removed 0.1.55 polish modes; read only to drop it from saved settings. */
    const val PREF = "polishMode"
    /** The foreground app's user-visible label (Echo's active app name), or its package name. */
    @JvmStatic fun appLabel(ctx: Context, pkg: String?): String? {
        if (pkg.isNullOrEmpty()) return null
        return try {
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString().ifBlank { pkg }
        } catch (_: Exception) {
            when(pkg) {
                "com.tencent.mm" -> "微信"
                "com.tencent.wework" -> "企业微信"
                "com.tencent.mobileqq" -> "QQ"
                else -> pkg
            }
        }
    }
    @JvmStatic fun inserted(length: Int, start: Int, end: Int, text: CharSequence?, value: String): Boolean {
        if (text == null || start !in 0..length || end !in start..length) return false
        return text.length == length - (end-start) + value.length && text.regionMatches(start,value,0,value.length)
    }
    @JvmStatic fun recoverable(e: Exception) = e !is Net.HttpError && AudioSession.transientFailure(e)
    fun online(ctx: Context): Boolean? = try {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        cm?.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ?: false
    } catch (_: RuntimeException) { null }
}
