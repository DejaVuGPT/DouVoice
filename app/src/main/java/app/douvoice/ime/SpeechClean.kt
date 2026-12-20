package app.douvoice.ime
import java.util.regex.Matcher
import java.util.regex.Pattern

/** Only collapse familiar restarts; leave arbitrary words and meaning to the editor. */
object SpeechClean {
 private const val PAUSE = "[ \\t]*[,，、…]?[ \\t]*"
 private const val START = "(^|[，,。！？!?；;：:\\s])"
 private val STUTTER = Pattern.compile(START+
  "([我你他她它这那就先])(?:"+PAUSE+"\\2)++(?=[想觉认希建打要们是有可会能需来把请说在去看帮给得个样种边次里别做让])")
 private val LEAD = Pattern.compile("先(?:先)++(?=别|看|去|把|做|说|发|让|试|用|等)")
 private val RESTART = Pattern.compile(
  "(我觉得|我认为|我的意思是|我的意思|我想说|我想问|我想要|我希望|我建议|我这边|你帮我|麻烦你|能不能|可不可以|就是说|也就是说|然后呢|然后|就是|所以|但是|因为|其实|比如说|比如|这个|那个|这边|那边|我们先|我们要|我需要|我打算|怎么说呢|还有就是|还有呢|帮我把|能帮我)"+
  "(?:"+PAUSE+"\\1)++(?=[\\p{IsHan}A-Za-z0-9，,。！？!?；;：:\\s]|\$)")
 private val HESITATION = Pattern.compile(START+"(?:(?:嗯+[，, ]+)?(?:[呃额]+[，, ]+){1,8}|嗯{2,}[，, ]+)(?=我|你|咱|我们|这个|那个|然后|就是|其实|所以|但是|请|麻烦)")
 private val QUOTED = Pattern.compile("[“”‘’「」『』\"\\x60]|逐字|原样|照着念|重复[一两三四五0-9]次")
 private val INNER_FILLER = Pattern.compile("(?<=[，,；;])\\s*(?:嗯|呃|那个|就是说)(?:[、 ]*(?:嗯|呃))*[，,]+")
 private val STALLED_LEAD = Pattern.compile("^那个(?=我我|你你|我们我们)")
 private val FALSE_LEAD = Pattern.compile("^(?:呃[，, ]+|(?:那个|就是说)[，, ]+)(?=我|你|请|麻烦|帮我|我们)")
 private val SAME_CLAUSE = Pattern.compile("(^|[，,。！？；;])([\\p{IsHan}]{5,26})(?:[，,]\\2)+(?=[，,。！？；;]|\$)")
 private val EMPHASIS = Pattern.compile("很|太|特别|一定|千万|必须|绝对|真的|记住|拜托|求你|再说一遍|重复|别|不")
 private val TOPIC = Pattern.compile("([，,；;])\\s*(?=(?:另外|还有一件事|最后一件事|第二点|第三点)(?=[，,：:]|[我要是这那]))")
 private val READY = Pattern.compile("(?:好|好的|好啊|好吧|没问题|可以|可以了|收到|收到了|知道了|明白了|谢谢|谢谢你|辛苦了|不客气|不用谢|没关系|早安|晚安|明天见|再见|马上到|我到了|稍等一下|我知道了|我明白了|已经收到|收到谢谢|好的谢谢|辛苦你了|等我一下|稍等片刻|马上回来|我在路上|一会儿见|晚点联系|回头再说|没问题的|没事的|可以的|好嘞|明白|了解了|已收到|下午好|早上好|晚上好)[。！!]?")
 @JvmStatic fun fallback(raw: String): String {
  val text = clean(raw)
  if (text.length > 12000 || QUOTED.matcher(text).find()) return text
  var candidate = FALSE_LEAD.matcher(text).replaceFirst("")
  candidate = INNER_FILLER.matcher(candidate).replaceAll("")
  val m = SAME_CLAUSE.matcher(candidate)
  val b = StringBuffer()
  while (m.find()) {
   val repeated = checkNotNull(m.group(2))
   if (!EMPHASIS.matcher(repeated).find())
    m.appendReplacement(b, Matcher.quoteReplacement(checkNotNull(m.group(1)) + repeated))
  }
  m.appendTail(b)
  candidate = b.toString()
  if (candidate.length >= 25) candidate = TOPIC.matcher(candidate).replaceAll(Matcher.quoteReplacement("。\n\n"))
  return if (candidate.isEmpty() || !DraftGuard.preserves(raw, candidate)) text else candidate
 }

 @JvmStatic fun ready(raw: String, vocab: String) =
  raw.length <= 6 && READY.matcher(raw).matches() && vocab.trim { it <= ' ' }.isEmpty()

 @JvmStatic fun clean(raw: String): String {
  if (raw.length > 12000 || QUOTED.matcher(raw).find()) return raw
  var out = STALLED_LEAD.matcher(raw).replaceFirst("")
  for (i in 0..1) {
   val prev = out
   out = HESITATION.matcher(out).replaceAll("\$1")
   out = STUTTER.matcher(out).replaceAll("\$1\$2")
   out = LEAD.matcher(out).replaceAll("先")
   out = RESTART.matcher(out).replaceAll("\$1")
   if (out == prev) break
  }
  return if (out == raw || out.isEmpty() || !DraftGuard.preserves(raw, out)) raw else out
 }
}
