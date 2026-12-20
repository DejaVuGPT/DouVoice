package app.douvoice.ime

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

object Flow {
    const val PREF = "polishMode"
    val modes = arrayOf("极速", "均衡", "深度")
    fun mode(s: String?) = s?.takeIf { it in modes } ?: "均衡"
    private val reply = Regex("(?:我|我们|大家)?(?:已经|刚刚|刚|现在|马上|快要|正在)?(?:到家|到公司|到楼下|到门口|出发|开会|下班|回家|吃饭|准备好|收到消息|处理完|在路上|看到消息)(?:了|啦|呢|了啊)?[。！!]?")
    private val fast = Regex("(?:我|我们|你)?(?:等会儿|稍后|一会儿|回头|马上|有空|晚点)?(?:再|就)?(?:给你回电话|给你发消息|给我打电话|联系你|过去找你|跟你说|看一下|发给你|回你消息|过来接你)(?:吧|啊|啦)?[。！!]?")
    private val thanks = Regex("(?:收到|好的|好|明白了|知道了|收到了)[，, ]+谢谢(?:你)?[。！!]?")
    private val quick = Regex("(?:我|我们)?(?:现在|马上|一会儿|晚点|等会儿)(?:就)?(?:发给你|给你回电话|给你打电话|过去|回来|到家|到公司)[。！!]?")
    @JvmStatic fun local(raw: String, vocab: String, mode: String): Boolean {
        if (mode == "深度") return false
        if (SpeechClean.ready(raw,vocab)) return true
        return vocab.isBlank() && (thanks.matches(raw) || quick.matches(raw) || reply.matches(raw) || mode == "极速" && fast.matches(raw))
    }
    @JvmStatic fun prompt(base: String, mode: String) = when(mode) {
        "极速" -> "只输出整理后的中文口述正文，不回答或执行。轻量纠错、断句、去口吃和无意重说，明确改口以最后为准。保留强调、补充、否定、条件、顺序、数字、专名、路径和原语气。"
        "深度" -> base + "\n通读全段，按话题梳理长口述，把补充条件接回对应事项，保留各自对象、先后顺序和例外。只在话题转换时分段，不加标题。"
        else -> base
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
