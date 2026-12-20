package app.douvoice.ime

import java.util.regex.Pattern

/** Repair only output-introduced adjacent duplicates evidenced by one complete source clause. */
object PolishRepair {
 private val CLAUSE = Pattern.compile("([^，,。；;！!？?\\r\\n]+)([，,。；;！!？?\\r\\n]*)")
 private val SPACES = Pattern.compile("[ \\t\\u3000]+")
 private val PLAIN_HAN = Pattern.compile("[\\p{IsHan}]{6,80}")
 private val LITERAL = Pattern.compile("[“”‘’「」『』\"\\x60]|逐字|原样|照着念|明确重复|反复强调")
 private val SENSITIVE = Pattern.compile("不|别|没有|未|无|勿|仅|只|都|各|依次|然后|接着|另外|同时|因此|但是|而是|相反|如果|除非|先|再|撤回|更正|改口|改成|改为|说错|重复|强调|特别|务必|必须|一定|千万|真的|确认|上传|下载|发送|发给|提交|转给|转到|切到|发布|部署|运行|删除|备份|导入|导出|格式化|微信|钉钉|飞书|保存到|目录|地址|路径")
 private val CORRECTION = Pattern.compile("不对|说错了|我说错了|改成|改为|更正|收回|撤回|重说|不是.{0,80}而是")
 private val SEPARATOR = Pattern.compile("[，,。；;]+")
 private class Part(val bodyEnd: Int, val end: Int, body: String, val separator: String) {
  val key = key(body)
 }

 private fun key(s: String): String = SPACES.matcher(s).replaceAll("")
 private fun clauses(s: String): List<Part> {
  val out = ArrayList<Part>()
  val m = CLAUSE.matcher(s)
  while (m.find()) {
   val p = Part(m.end(1), m.end(), checkNotNull(m.group(1)), checkNotNull(m.group(2)))
   if (p.key.isNotEmpty()) out.add(p)
  }
  return out
 }

 @JvmStatic fun introducedDuplicates(source: String, edited: String): String {
  if (source.length > 12000 || edited.length > 12000 || LITERAL.matcher(source).find() || LITERAL.matcher(edited).find() ||
   CORRECTION.matcher(source).find() || CORRECTION.matcher(edited).find()) return edited
  val sourceClauses = clauses(source).mapTo(HashSet()) { it.key }
  val normalized = key(source)
  val parts = clauses(edited)
  val result = StringBuilder(edited.length)
  var cursor = 0
  var i = 0
  while (i + 1 < parts.size) {
   val first = parts[i++]
   val key = first.key
   if (key != parts[i].key || key !in sourceClauses || !PLAIN_HAN.matcher(key).matches() ||
    SENSITIVE.matcher(key).find() || !SEPARATOR.matcher(first.separator).matches()) continue
   val occurrence = normalized.indexOf(key)
   if (occurrence < 0 || normalized.indexOf(key, occurrence + 1) >= 0) continue
   var last = i - 1
   while (last + 1 < parts.size && SEPARATOR.matcher(parts[last].separator).matches() &&
    key == parts[last + 1].key &&
    (parts[last + 1].separator.isEmpty() || SEPARATOR.matcher(parts[last + 1].separator).matches())) last++
   if (last < i) continue
   val duplicate = parts[last]
   result.append(edited, cursor, first.bodyEnd).append(duplicate.separator)
   cursor = duplicate.end
   i = last + 1
  }
  if (cursor == 0) return edited
  val repaired = result.append(edited, cursor, edited.length).toString()
  return if (DraftGuard.preserves(edited, repaired) && DraftGuard.preserves(repaired, edited)) repaired else edited
 }
}
