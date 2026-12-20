package app.douvoice.ime

import java.util.Locale
import java.util.regex.Pattern

/** Retain counts for known product names only, never arbitrary dictated phrases. */
object FamiliarTerms {
 private val TERMS = arrayOf("Codex", "ChatGPT", "DeepSeek", "Wispr Flow", "WordPress", "VPS", "OpenCode Go", "豆豆语音", "悬浮球", "Gboard", "Echo", "API", "Android")
 private val hits = IntArray(TERMS.size)
 private val matchers = Array(TERMS.size) { i ->
  Pattern.compile("(?<![a-zA-Z0-9])" + Pattern.quote(TERMS[i]) + "(?![a-zA-Z0-9])", Pattern.CASE_INSENSITIVE)
 }

 @JvmStatic @Synchronized fun learn(text: String) {
  for (i in hits.indices) if (hits[i] < 2 && matchers[i].matcher(text).find()) hits[i]++
 }

 @JvmStatic @Synchronized fun suggest(text: String, manual: String): String {
  val words = StringBuilder(manual)
  val lower = text.lowercase(Locale.ROOT).replace(" ", "")
  for ((i, name) in TERMS.withIndex()) {
   if (hits[i] >= 2 && lower.contains(name.lowercase(Locale.ROOT).replace(" ", "")) && !manual.contains(name)) {
    if (words.isNotEmpty()) words.append('\n')
    words.append(name)
   }
  }
  return words.toString()
 }
}
