package app.douvoice.ime

import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

// Only the final, complete transcript is eligible for cloud cleanup.
internal class PolishResult(
 @JvmField val text: String,
 @JvmField val status: String,
 @JvmField val why: VoiceJournal.Reason,
 @JvmField val code: Int
) {
 constructor(text: String, status: String) : this(text, status, VoiceJournal.Reason.TIMEOUT, 0)

 fun interface Editor {
  @Throws(Exception::class) fun edit(whole: String): String?
 }

 companion object {
  @JvmField var last = ""

  @JvmStatic fun finish(raw: String, enabled: Boolean, configured: Boolean, vocabulary: String, edit: Editor): PolishResult {
   return process(raw, enabled, configured, vocabulary, "均衡", edit)
  }

  fun process(raw: String, enabled: Boolean, configured: Boolean, vocabulary: String, mode: String, edit: Editor): PolishResult {
   if (!enabled) return PolishResult(raw, "润色未开启 · 转写原文", VoiceJournal.Reason.POLISH_OFF, 0)
   return prepared(raw, SpeechClean.clean(raw).ifEmpty { raw }, configured, vocabulary, mode, edit)
  }

  fun prepared(raw: String, local: String, configured: Boolean, vocabulary: String, mode: String, edit: Editor): PolishResult {
   if (Flow.local(local, vocabulary, mode))
    return PolishResult(local, "本地整理完成 · 常用短句", VoiceJournal.Reason.SHORT_REPLY, 0)
   if (!configured)
    return PolishResult(local, "本地整理完成 · AI 配置不完整", VoiceJournal.Reason.POLISH_SETTINGS, 0)
   return try {
    val response = edit.edit(local)
    if (response == null || response.trim { it <= ' ' }.isEmpty())
     return PolishResult(local, "AI 异常回退 · 润色返回空白", VoiceJournal.Reason.EMPTY_RESPONSE, 0)
    val result = PolishRepair.introducedDuplicates(local, response)
    if (!DraftGuard.preserves(local, result)) throw Net.ChangedNumber()
    if (result == local) PolishResult(result, "AI 检查无须修改", VoiceJournal.Reason.POLISH_UNCHANGED, 0)
    else PolishResult(result, "AI 润色完成", VoiceJournal.Reason.POLISH_APPLIED, 0)
   } catch (_: Net.IncompletePolish) {
    recovery(raw, "润色返回不完整", VoiceJournal.Reason.POLISH_INCOMPLETE)
   } catch (_: SocketTimeoutException) {
    timeout(raw)
   } catch (e: Exception) {
    PolishResult(local, "AI 异常回退 · " + reason(e),
     if (e is Net.ChangedNumber) VoiceJournal.Reason.GUARDED_NUMBER else VoiceJournal.from(e), VoiceJournal.code(e))
   }
  }

  @JvmStatic fun timeout(raw: String) = recovery(raw, "润色超时", VoiceJournal.Reason.TIMEOUT)

  private fun recovery(raw: String, cause: String, why: VoiceJournal.Reason): PolishResult {
   // No partial model text, or speculative deletion of full repeated source clauses.
   val cleaned = SpeechClean.clean(raw)
   val local = if (cleaned.isNotEmpty() && DraftGuard.preserves(raw, cleaned)) cleaned else raw
   return PolishResult(local, "AI 异常回退 · " + cause + " · " +
    if (raw == local) "转写原文" else "保守本地整理", why, 0)
  }

  @JvmStatic fun reason(e: Exception): String = when (e) {
   is Net.ChangedNumber -> "数字或否定词校验未通过"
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

 fun timed(start: Long): PolishResult =
  if (start <= 0) this else PolishResult(text, status + " · " + maxOf(0, RunTiming.now() - start) + " ms", why, code)
}
