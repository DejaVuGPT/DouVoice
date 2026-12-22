package app.douvoice.ime
import java.text.Normalizer
import java.util.Locale
import java.util.regex.Matcher
import java.util.regex.Pattern

object DraftGuard {
 private const val SEP = "[-./:：]"
 private const val UNITS = "个百分点|万元|亿元|美元|元|块钱|人民币|小时|分钟|秒|公斤|千克|毫克|厘米|毫米|公分|公里|千米|米|mm|cm|km|年|月|日|号|点|分|页|张|份|件|个|台|天|周|岁|GB|MB|TB|Hz|kHz|MHz|GHz|%|℃"
 private const val NUMBER = "(?:[vV][ ]*)?(?:[+−-][ ]*)?[0-9]+(?:[ ]*"+SEP+"[ ]*[0-9]+)*(?:[ ]*(?:"+UNITS+"))?"
 private const val HAN = "[零〇一二两三四五六七八九十百千万亿]+(?:点[零〇一二两三四五六七八九]+)?[ ]*(?:"+UNITS+")"
 private val TOKEN = Pattern.compile("(?:[¥\$€￥][ ]*)?(?:"+NUMBER+"|"+HAN+")", Pattern.CASE_INSENSITIVE)
 private const val NUM_CHUNK = "(?:"+NUMBER+"|"+HAN+")"
 private val CORRECTION = Pattern.compile("("+NUM_CHUNK+")\\s*[,，。;；、]?\\s*(?:(?:啊|呃|嗯|那个)[,，。 ]*)?(?:不对|说错了|我说错了|改成)\\s*[,，。;；、]?\\s*(?:应该是|是|改成)?\\s*(?="+NUM_CHUNK+")",Pattern.CASE_INSENSITIVE)
 private val QUOTE = Pattern.compile("“[^”]*”|‘[^’]*’|「[^」]*」|『[^』]*』|\"[^\"]*\"|\\x60[^\\x60]*\\x60")
 private val NEG = Pattern.compile("(先别|不要|(?<!能)不能|不许|禁止|暂不|先不|不得|请勿|千万别|(?<![特分识辨区差告离送性类个鉴判甄级组另])别(?!人|的|处|名|称|字)|不(?=发|上传|导出|删除|覆盖|保存|部署|运行|打印|发送|发布|修改|更改|连接|公开|分享|提交|安装|更新|重启|关闭|打开|换|用)|不是(?!很|太|特别))(?!超过|大于|小于|少于|多于|低于|高于)[ \\t]*(?:(?:先|再|去)[ \\t]*)?(上传|导出|删除|覆盖|保存|部署|运行|打印|发送|发布|修改|更改|连接|公开|分享|提交|安装|更新|重启|关闭|打开|发|改|换|用)?")
 private const val CHANNEL = "企业微信|微信|QQ|Telegram|钉钉|飞书"
 private val TARGET = Pattern.compile(CHANNEL, Pattern.CASE_INSENSITIVE)
 private val SUFFIX_TARGET = Pattern.compile("[ \\t]*(?:(?:到|至|给|在)[ \\t]*)?(?:" + CHANNEL + ")(?:[ \\t]*(?:和|及|或|或者|、)[ \\t]*(?:" + CHANNEL + "))*", Pattern.CASE_INSENSITIVE)
 private val SCOPE = Pattern.compile("不超过|不得超过|不能超过|不能大于|最多|至多|不多于|不小于|不低于|不少于|至少|最少|超过|大于|高于|小于|少于|低于|仅限|只限|只允许|仅允许|只在|仅在|仅当|只有|除非|否则|之前|以后|之后|以内|之内|以上|以下|分别|各自|可以不用|可以不|不必|无需|无须")
 private val ADJACENT = Pattern.compile("\\s*[:：]?\\s*(?:(?:打|取|要|用|留)[ \\t]*)?")
 private val DEGREE = Pattern.compile(
   "(?<=有)一点(?=[儿点大小快慢高低轻重难容易奇怪贵便宜长短冷热差好累卡远近]|[，。！？,!?]|\$)"
   +"|(?<=[大小快慢高低轻重长短冷热远近])一点(?=[儿点，。！？,!?]|\$)"
   +"|(?<=稍微)一点儿?")
 private val SIMPLE = Pattern.compile("([一二两三四五六七八九十百千零]{1,7})("+UNITS+")")
 private val SPACES_IN_NUMBER = Regex("\\s+")
 // Accept only canonical spoken integers. Never guess shortened forms like 三百五.
 private fun integer(word: String): Int? {
  val digits="零一二三四五六七八九"
  val normalized=word.replace('两','二')
  var n=0
  var pending=0
  for (ch in normalized) {
   val unit=when(ch){'十'->10;'百'->100;'千'->1000;else->0}
   if(unit==0) pending=digits.indexOf(ch)
   else { n+=maxOf(1,pending)*unit; pending=0 }
  }
  n+=pending
  if(n !in 1..9999)return null
  val canonical=buildString {
   var zero=false
   for ((u,mark) in listOf(1000 to "千",100 to "百",10 to "十",1 to "")){
    val d=n/u%10
    if(d==0){if(isNotEmpty())zero=true;continue}
    if(zero)append('零')
    zero=false
    if(!(u==10 && d==1 && isEmpty()))append(digits[d])
    append(mark)
   }
  }
  return n.takeIf { canonical==normalized }
 }
 private val FILE = Regex("""(?i)[a-z0-9_][a-z0-9_.-]*[.](?:apk|aab|zip|pdf|docx?|xlsx?|json|txt|csv|kt|java|png|jpe?g)\b""")
 private val link = Regex("""https?://[A-Za-z0-9._~:/?#@!&%+=-]+""", RegexOption.IGNORE_CASE)
 private fun links(s: String) = link.findAll(s).map { it.value.trimEnd('.', '!', '?') }.toSet()
 private fun files(s:String)=FILE.findAll(s).map{it.value}.toList()
 private fun text(s: String) = Normalizer.normalize(s, Normalizer.Form.NFKC).replace('\u2212', '-')

 @JvmStatic fun applyExplicitCorrections(raw: String): String {
  var t = text(raw)
  do {
   val prev = t
   t = removeExplicitCorrections(t)
  } while (prev != t)
  return t
 }

 // Ambiguous "不是……而是……" is contrast unless the speaker explicitly retracts it.
 private fun removeExplicitCorrections(s: String): String {
  val correction = CORRECTION.matcher(s)
  val quote = QUOTE.matcher(s)
  val quoted = ArrayList<IntArray>()
  while (quote.find()) quoted.add(intArrayOf(quote.start(), quote.end()))
  val out = StringBuffer()
  while (correction.find()) {
   if (quoted.none { it[0] < correction.end() && correction.start() < it[1] }) correction.appendReplacement(out, "")
  }
  correction.appendTail(out)
  return out.toString()
 }

 private fun negatives(s: String): List<String> {
  val out = ArrayList<String>()
  val m = NEG.matcher(s)
  while (m.find()) {
   val marker = checkNotNull(m.group(1))
   val action = m.group(2)
   out.add(when {
    marker == "不是" -> "不是"
    action == null -> marker
    else -> {
     val targets = ArrayList<String>()
     var boundary = m.start()
     while (boundary > 0 && s[boundary - 1] !in "。；！？!?，,;：:\n\r") boundary--
     var names = TARGET.matcher(s.substring(boundary, m.start()))
     while (names.find()) targets.add(names.group().lowercase(Locale.ROOT))
     val suffix = SUFFIX_TARGET.matcher(s.substring(m.end()))
     if (suffix.lookingAt()) {
      names = TARGET.matcher(suffix.group())
      while (names.find()) targets.add(names.group().lowercase(Locale.ROOT))
     }
     targets.sort()
     (if (marker == "暂不") marker else "!") + (if (action == "更改") "修改" else action) + targets
    }
   })
  }
  out.sort()
  return out
 }

 private fun scopes(s: String): List<String> {
  val out = ArrayList<String>()
  val m = SCOPE.matcher(s)
  while (m.find()) {
   val tail = s.substring(m.end())
   val gap = ADJACENT.matcher(tail)
   gap.lookingAt()
   val amount = TOKEN.matcher(tail).region(gap.end(), tail.length)
   val op = when (val marker = m.group()) {
    "最多", "至多", "不多于", "不得超过", "不能超过", "不能大于" -> "不超过"
    "最少", "不少于", "不小于", "不低于" -> "至少"
    "大于", "高于" -> "超过"
    "少于", "低于" -> "小于"
    "只限" -> "仅限"
    "只允许" -> "仅允许"
    "只在" -> "仅在"
    "以后" -> "之后"
    "之内" -> "以内"
    "各自" -> "分别"
    else -> marker
   }
   out.add(op + if (amount.lookingAt()) ":" + tokens(amount.group()) else "")
  }
  return out
 }

 @JvmStatic fun tokens(value: String): List<String> {
  val m = TOKEN.matcher(DEGREE.matcher(text(value)).replaceAll(" "))
  val result = ArrayList<String>()
  while (m.find()) {
   var t = m.group().replace(SPACES_IN_NUMBER, "").replace("块钱","元").replace("千克","公斤")
    .replace("公分","厘米").replace("千米","公里").lowercase(Locale.ROOT)
   t = when {
    t.endsWith("mm") -> t.dropLast(2) + "毫米"
    t.endsWith("cm") -> t.dropLast(2) + "厘米"
    t.endsWith("km") -> t.dropLast(2) + "公里"
    else -> t
   }
   if (t.startsWith("v")) t = t.substring(1)
   result.add(t)
  }
  return result
 }

 // Only collapse bare, adjacent, exactly repeated print/count clauses. A third
 // clause can only be a stock print format, never an object, added amount or instruction.
 private const val PRINT_ACTION = "(?:打印|打)"
 private const val PRINT_COUNT = "(?:[0-9]+|[一二两三四五六七八九十百千]+)[ \\t]*份"
 private val PRINT_STUTTER = Pattern.compile("(^|[。！？!?;\\r\\n])[ \\t]*(?:请[ \\t]*)?(?:先[ \\t]*)?(("+PRINT_ACTION+")[ \\t]*("+PRINT_COUNT+"))[ \\t]*,[ \\t]*\\3[ \\t]*\\4[ \\t]*(?:,[ \\t]*(?:黑白|彩色)(?:单面|双面)?[ \\t]*)?(?=\$|[。！？!?;\\r\\n])")
 private const val ORDER_ACTION = "备份|刷入|保存|提交|安装|重启|导出|删除|检查|确认|发送|打印|部署"
 private const val ORDER_START = "(?:^|[,。！？!?;:\\r\\n])[ \\t]*(?:请[ \\t]*)?"
 private const val ORDER_END = "[ \\t]*(?=\$|[,。！？!?;\\r\\n])"
 private val FIRST_THEN = Pattern.compile(ORDER_START+"先[ \\t]*("+ORDER_ACTION+")[ \\t]*,?[ \\t]*(?:然后再?|再)[ \\t]*("+ORDER_ACTION+")"+ORDER_END)
 private val DONE_THEN = Pattern.compile(ORDER_START+"("+ORDER_ACTION+")(?:完成|完|好)[ \\t]*,?[ \\t]*再[ \\t]*("+ORDER_ACTION+")"+ORDER_END)
 private fun intersectsQuote(s: String, start: Int, end: Int): Boolean {
  val m = QUOTE.matcher(s)
  while (m.find()) if (m.start() < end && start < m.end()) return true
  return false
 }

 private fun repeatedPrintTokens(intended: String): List<String> {
  val m = PRINT_STUTTER.matcher(intended)
  val out = StringBuilder()
  var copied = 0
  while (m.find()) {
   if (intersectsQuote(intended, m.start(), m.end())) continue
   out.append(intended, copied, m.end(2))
   copied = m.end()
  }
  return tokens(out.append(intended, copied, intended.length).toString())
 }

 private fun orderPairs(s: String): Set<String> {
  val pairs = HashSet<String>()
  for (pattern in arrayOf(FIRST_THEN, DONE_THEN)) {
   val m = pattern.matcher(s)
   while (m.find()) {
    val first = m.group(1) ?: continue
    val second = m.group(2) ?: continue
    if (first != second && !intersectsQuote(s, m.start(), m.end())) pairs.add("$first:$second")
   }
  }
  return pairs
 }

 private fun reversesExplicitOrder(intended: String, out: String): Boolean {
  val before = orderPairs(intended)
  val after = orderPairs(out)
  return before.any { pair ->
   val backward = pair.substringAfter(':')+":"+pair.substringBefore(':')
   backward !in before && backward in after
  }
 }

 // Only restore simple, provably equivalent spoken integers.
 @JvmStatic fun restore(raw: String, edited: String): String {
  if (preserves(raw, edited)) return edited
  val intended = applyExplicitCorrections(raw)
  val repeated = repeatedPrintTokens(intended)
  val original = if (repeated.size == tokens(edited).size) repeated else tokens(intended)
  val m = TOKEN.matcher(edited)
  val result = StringBuffer()
  var i = 0
  while (m.find()) {
   if (i >= original.size) return edited
   val before = original[i++]
   val after = m.group()
   val spoken = SIMPLE.matcher(before)
   if (!spoken.matches()) continue
   val n = checkNotNull(spoken.group(1))
   val value = integer(n) ?: continue
   if (after.replace(" ", "") == value.toString() + checkNotNull(spoken.group(2)))
    m.appendReplacement(result, Matcher.quoteReplacement(before))
  }
  m.appendTail(result)
  return if (preserves(raw, result.toString())) result.toString() else edited
 }

 @JvmStatic fun preserves(source: String, edited: String): Boolean {
  if(source==edited)return true
  if(("://" in source || "://" in edited) && links(source)!=links(edited)) return false
  if(('.' in source || '.' in edited) && files(source)!=files(edited))return false
  val intended = applyExplicitCorrections(source)
  val out = text(edited)
  val actual = tokens(out)
  return (tokens(intended) == actual || repeatedPrintTokens(intended) == actual) &&
   negatives(intended) == negatives(out) && scopes(intended) == scopes(out) && !reversesExplicitOrder(intended, out)
 }
}
