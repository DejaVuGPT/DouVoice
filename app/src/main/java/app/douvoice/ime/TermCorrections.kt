package app.douvoice.ime

import java.util.TreeMap
import java.util.regex.Pattern
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

object TermCorrections {
 const val PREF = "termCorrections019"
 const val LIMIT = 100
 const val STOPS = "。！？!?；;\n\r"
 val META = Pattern.compile("误识别|听成|识别成|应该写|错别字|写成|改成|“[^”]*”|「[^」]*」|《[^》]*》")
 val LITERAL = Pattern.compile("(?i)(?:\\b(?:https?://|www\\.)|[A-Z]:\\\\|(?:^|\\s)[~/]|\\S+@)\\S+|\\x60[^\\x60]*\\x60")
 val NEG = Pattern.compile("不要|先别|不许|不能|不得|禁止|勿|暂不|先不|别发|不发")
 @JvmStatic fun mention(s: String): Pattern = Pattern.compile(
  "(?<![A-Za-z0-9_])" + Pattern.quote(s) + "(?![A-Za-z0-9_])",
  Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
 )

 class Entry(wrong: String, right: String, context: String) {
  @JvmField val wrong = wrong.trim { it <= ' ' }
  @JvmField val right = right.trim { it <= ' ' }
  @JvmField val context = context.trim { it <= ' ' }
  @JvmField val pattern = mention(this.wrong)
  @JvmField val cues: MutableList<Pattern> = ArrayList()

  init {
   for (cue in this.context.split(Regex("[,，、]"))) {
    val s = cue.trim { it <= ' ' }
    if (s.isNotEmpty() && !s.equals(this.wrong, ignoreCase = true) && !s.equals(this.right, ignoreCase = true))
     cues.add(mention(s))
   }
  }

  fun valid(): Boolean = word(wrong) && word(right) && wrong != right && context.length <= 120 &&
   !context.matches(Regex("(?s).*\\p{C}.*")) && (context.isEmpty() || cues.isNotEmpty()) &&
   DraftGuard.preserves(wrong, right) && DraftGuard.preserves(right, wrong) &&
   digits(wrong) == digits(right) && !NEG.matcher(wrong).find() && !NEG.matcher(right).find()

  fun inContext(text: String): Boolean = context.isEmpty() || cues.any { it.matcher(text).find() }
 }

 @JvmStatic fun word(s: String): Boolean = s.length <= 60 && s.matches(Regex("(?s).*\\p{L}.*")) &&
  !s.matches(Regex("(?s).*[\\p{C}。！？!?；;].*"))
 @JvmStatic fun digits(s: String): String = s.replace(Regex("[^\\p{Nd}]"), "")
 @JvmStatic fun duplicate(entries: List<Entry>, entry: Entry, skip: Int): Boolean =
  entries.withIndex().any { (i,e) -> i != skip && e.wrong.equals(entry.wrong, ignoreCase = true) }

 @JvmStatic fun read(stored: String): MutableList<Entry> {
  val result = ArrayList<Entry>()
  try {
   val a = JSONArray(stored)
   for (i in 0 until a.length()) {
    if (result.size >= LIMIT) break
    val j = a.optJSONObject(i) ?: continue
    val wrong = j.optString("wrong")
    val right = j.optString("right")
    val context = j.optString("context")
    if (wrong.length > 60 || right.length > 60 || context.length > 120) continue
    val e = Entry(wrong, right, context)
    if (e.valid() && !duplicate(result, e, -1)) result.add(e)
   }
  } catch (_: JSONException) {}
  return result
 }

 @JvmStatic fun encode(entries: List<Entry>): String {
  val a = JSONArray()
  for (e in entries) {
   try {
    a.put(JSONObject().put("wrong", e.wrong).put("right", e.right).put("context", e.context))
   } catch (impossible: JSONException) {
    throw IllegalArgumentException(impossible)
   }
  }
  return a.toString()
 }

 @JvmStatic fun apply(raw: String, entries: List<Entry>): String {
  if (entries.isEmpty() || raw.isEmpty()) return raw
  val literals = ArrayList<IntArray>()
  val protect = LITERAL.matcher(raw)
  while (protect.find()) literals.add(intArrayOf(protect.start(), protect.end()))
  val edits = TreeMap<Int, Replacement>()
  for (e in entries) {
   if (!e.valid()) continue
   val m = e.pattern.matcher(raw)
   while (m.find()) {
    if (literals.any { it[0] < m.end() && m.start() < it[1] }) continue
    var a = m.start()
    var b = m.end()
    while (a > 0 && raw[a - 1] !in STOPS) a--
    while (b < raw.length && raw[b] !in STOPS) b++
    if (META.matcher(raw.substring(a, b)).find() ||
     !e.inContext(raw.substring(a, m.start()) + " " + raw.substring(m.end(), b))) continue
    val old = edits[m.start()]
    if (old == null || old.end < m.end()) edits[m.start()] = Replacement(m.end(), e.right)
   }
  }
  val out = StringBuilder(raw.length)
  var offset = 0
  for ((start, r) in edits) {
   if (start < offset) continue
   out.append(raw, offset, start).append(r.text)
   offset = r.end
  }
  if (offset == 0) return raw
  val result = out.append(raw, offset, raw.length).toString()
  return if (DraftGuard.preserves(raw, result) && DraftGuard.preserves(result, raw)) result else raw
 }

 class Replacement(@JvmField val end: Int, @JvmField val text: String)
}
