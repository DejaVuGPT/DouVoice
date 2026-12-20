package app.douvoice.ime

import java.util.concurrent.CancellationException

/** A dictation is polished once, after transcription has finished. */
class PolishPlan(private val editor: Editor) : AutoCloseable {
 fun interface Editor {
  @Throws(Exception::class) fun edit(text: String): String
 }
 @Volatile private var closed = false
 private var started = false

 companion object {
  @JvmStatic fun style(pkg: String?, search: Boolean): String {
   if (search) return "搜索框里保留原查询和限定条件，不补句号。"
   return when (pkg) {
    "com.tencent.mm", "com.tencent.wework", "com.tencent.mobileqq", "org.telegram.messenger" -> "聊天消息，保留随意口吻和语气，不套用书面格式。"
    "com.openai.chatgpt", "com.anthropic.claude" -> "技术指令，保留全部约束、英文标识和路径，不回答问题。"
    "com.google.android.gm", "com.microsoft.office.outlook" -> "邮件正文，语气得体，不添加称呼、署名。"
    "com.google.android.keep", "com.miui.notes" -> "笔记按主题分段，勿删细节。"
    else -> ""
   }
  }

 }
 @Throws(Exception::class)
 fun finish(text: String): String {
  synchronized(this) {
   if (closed || started) throw CancellationException()
   started = true
  }
  val out = editor.edit(text)
  if (closed) throw CancellationException()
  if (out.isEmpty() || !DraftGuard.preserves(text, out)) throw Net.ChangedNumber()
  return out
 }
 @Synchronized override fun close() { closed = true }
}
