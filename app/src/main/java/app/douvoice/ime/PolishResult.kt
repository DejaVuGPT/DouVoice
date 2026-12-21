package app.douvoice.ime

import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

// Only the final, complete transcript is eligible for cloud cleanup.
internal class PolishResult @JvmOverloads constructor(
 @JvmField val text: String,
 @JvmField val status: String,
 @JvmField val why: VoiceJournal.Reason,
 @JvmField val code: Int,
 /** False when nothing may be filled: a failed English translation never falls back to Chinese. */
 @JvmField val fill: Boolean = true,
 /** Raw transcript kept for 复制未填入的草稿 when [fill] is false. */
 @JvmField val recovery: String? = null,
 @JvmField val translate: Boolean = false
) {
 companion object {
  @JvmField var last = ""

  @JvmStatic fun reason(e: Exception): String = when (e) {
   is EchoPolishError -> e.message ?: "润色失败"
   is Net.IncompletePolish -> "LLM 处理结果被截断或拦截"
   is Net.HttpError -> when (e.code) {
    401, 403 -> "润色密钥或权限错误 · HTTP " + e.code
    404 -> "找不到润色地址或模型 · HTTP 404"
    429 -> "润色接口限流或额度不足 · HTTP 429"
    else -> "润色接口错误 · HTTP " + e.code
   }
   is SocketTimeoutException -> "润色超时"
   is UnknownHostException, is ConnectException, is SSLException -> "润色连接失败"
   else -> "润色失败"
  }

  @JvmStatic fun publish(status: String) { last = status }
 }

 /** Journal step for this result: 英文直译 runs are recorded apart from 润色. */
 fun step(): VoiceJournal.Step = if (translate) VoiceJournal.Step.TRANSLATE else VoiceJournal.Step.POLISH

 fun timed(start: Long): PolishResult =
  if (start <= 0) this else PolishResult(text, status + " · " + maxOf(0, RunTiming.now() - start) + " ms", why, code, fill, recovery, translate)
}
