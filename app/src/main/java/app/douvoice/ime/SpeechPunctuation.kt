package app.douvoice.ime
import java.util.regex.Pattern

object SpeechPunctuation {
 private val FINAL_DOT = Pattern.compile("(?<![。.]|…)[。.]\$")
 private val INNER_STOP = Pattern.compile("\\.(?=\\s+[A-Z])|[。!?！？]")
 private val SPACES = Pattern.compile("[\\s，,、]+")
 private val SUBJECT = Pattern.compile("(?:我(?:们)?|你(?:们)?|您|他(?:们)?|她(?:们)?|它|这件事|这个(?:功能|版本|按钮)?|那件事)(?:已经|觉得|认为|打算|希望|建议|能不能|可不可以|必须|需要|想|要|会|想要|不能|不想|不是|正在|在|是|有|没有|没|到了|来了|走了|知道|可以|应该|不会|不需要|不行|准备|喜欢|解决|先|就|很|挺|别|发|给|试|说|去)(?=.)|^(?:我|你|他|她)(?:到了|来了|走了|知道了)\$")
 private val INSTRUCTION = Pattern.compile("^(?:请(?:你|您)?|麻烦|帮我|你帮我|不要|先别|先把|记得|明天记得|可不可以|能不能).{1,}")
 private val ENGLISH = Pattern.compile("(?i)^(?:i|we|you|he|she|they|it|this|that)\\s+(?:am|is|are|have|has|had|can|could|will|would|do|did|don't|want|need|think|like|works|worked|looks|look)\\b")
 private val PROSE = Pattern.compile("(?:因为.{1,}所以|如果.{1,}就|虽然.{1,}但是|不仅.{1,}而且|(?:已经|正在|需要|请|建议).{2,}(?:了|一下|出来|完成)|(?:可以|无法|已经|还没|尚未)(?:打开|保存|连接|运行|完成|发送|识别|修复))")
 @JvmStatic fun withoutDot(s: String): String = FINAL_DOT.matcher(s).replaceFirst("")

 @JvmStatic fun forInput(text: String?, search: Boolean): String? {
  if (text.isNullOrEmpty()) return text
  val value = text.trim { it <= ' ' }
  if (value.endsWith("…") || value.endsWith("...") || value.endsWith("。。") ||
   value.matches(Regex("(?s).*[！？!?，,；;：:“”「」『』\"]\$"))) return text
  val core = withoutDot(value)
  if (core.isEmpty()) return text
  // A newline is layout, not proof that a final label or list item is a sentence.
  val lineBreak = value.lastIndexOf('\n')
  if (lineBreak >= 0) {
   var start = lineBreak + 1
   while (start < value.length && (value[start] == ' ' || value[start] == '\t')) start++
   return value.substring(0, start) + (forInput(value.substring(start), search) ?: "")
  }
  if (INNER_STOP.matcher(core).find())
   return if (core == value) value + if (hasHan(value)) "。" else "." else text
  if (search) return core
  val sentence = SUBJECT.matcher(core).find() || INSTRUCTION.matcher(core).find() ||
   ENGLISH.matcher(core).find() || PROSE.matcher(core).find()
  if (sentence) return if (core == value) value + if (hasHan(value)) "。" else "." else text
  val compact = SPACES.matcher(core).replaceAll("")
  if (if (hasHan(core)) compact.length <= 12 else SPACES.split(core).size <= 5) return core
  return text
 }

 @JvmStatic fun hasHan(s: String): Boolean =
  s.codePoints().anyMatch { Character.UnicodeScript.of(it) == Character.UnicodeScript.HAN }
}
