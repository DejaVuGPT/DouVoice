package app.douvoice.ime

// Polish prompt, vocabulary section, transcript chunker, seam joining, context-leak detection,
// recent-history shaping and streamed response parsing are ported to Kotlin from
// Echo v1.5.0 (https://github.com/robbin/echo/tree/v1.5.0, Sources/EchoCore/Polisher.swift,
// Vocab.swift, ContextLeakDetector.swift, RecentHistoryContext.swift, Config.swift).
// Copyright (c) 2026 robbin. MIT License, see docs/ECHO-MIT.txt.

import java.io.IOException
import java.net.URI
import java.text.BreakIterator
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import org.json.JSONArray
import org.json.JSONObject


enum class OutputMode { POLISH, TRANSLATE_TO_ENGLISH }

/** Swift `Character` semantics: one extended grapheme cluster. */
internal object Graphemes {
    fun split(s: String): List<String> {
        if (s.isEmpty()) return emptyList()
        val it = BreakIterator.getCharacterInstance(Locale.ROOT)
        it.setText(s)
        val out = ArrayList<String>(s.length)
        var start = it.first()
        var end = it.next()
        while (end != BreakIterator.DONE) {
            out.add(s.substring(start, end)); start = end; end = it.next()
        }
        return out
    }
    fun count(s: String, limit: Int = Int.MAX_VALUE): Int {
        if (s.isEmpty()) return 0
        val boundaries = BreakIterator.getCharacterInstance(Locale.ROOT)
        boundaries.setText(s)
        var n = 0
        while (n < limit && boundaries.next() != BreakIterator.DONE) n++
        return n
    }
    fun first(s: String): Int = s.codePointAt(0)
    private val NEWLINES = setOf(0x0A, 0x0B, 0x0C, 0x0D, 0x85, 0x2028, 0x2029)
    fun isNewline(g: String) = g.isNotEmpty() && first(g) in NEWLINES
    fun isWhitespace(g: String): Boolean {
        if (g.isEmpty()) return false
        val c = first(g)
        return Character.isWhitespace(c) || Character.isSpaceChar(c) || c == 0x85
    }
    fun isLetter(g: String) = g.isNotEmpty() && Character.isLetter(first(g))
    fun isNumber(g: String): Boolean {
        if (g.isEmpty()) return false
        return when (Character.getType(first(g)).toByte()) {
            Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER -> true
            else -> false
        }
    }
    fun isAscii(g: String) = g.isNotEmpty() && g.all { it.code < 128 }
    fun isIdeographic(g: String) = g.isNotEmpty() && Character.isIdeographic(first(g))
    fun trim(s: String): String = s.trim()
    fun suffix(s: String, n: Int): String { val g = split(s); return g.subList(maxOf(0, g.size - n), g.size).joinToString("") }
}

enum class ChunkSeamKind {
    NATURAL_PARAGRAPH, SENTENCE, CONTINUATION, HARD_SLICE;

    val isMidSentence: Boolean get() = this == CONTINUATION || this == HARD_SLICE

    fun separator(left: String, right: String, mode: OutputMode = OutputMode.POLISH): String {
        if (isMidSentence) {
            val lg = Graphemes.split(left); val rg = Graphemes.split(right)
            val last = lg.lastOrNull() ?: return ""
            val first = rg.firstOrNull() ?: return ""
            if (mode == OutputMode.TRANSLATE_TO_ENGLISH) {
                val endsWord = Graphemes.isLetter(last) || Graphemes.isNumber(last) || last in ",;.:!?)]}\"”’%".map { it.toString() }
                val startsWord = Graphemes.isLetter(first) || Graphemes.isNumber(first) || first in "([{\"“‘$".map { it.toString() }
                return if (endsWord && startsWord) " " else ""
            }
            fun isAsciiWord(ch: String) = Graphemes.isAscii(ch) && (Graphemes.isLetter(ch) || Graphemes.isNumber(ch))
            if (!isAsciiWord(first)) return ""
            return if (isAsciiWord(last) || last in listOf(",", ";", ".")) " " else ""
        }
        // Only the two lines touching the seam determine whether a list continues.
        val lastLine = left.split(LINE_BREAK).lastOrNull { it.isNotEmpty() } ?: ""
        val firstLine = right.split(LINE_BREAK).first()
        val continuesList = LIST_PREFIX.containsMatchIn(lastLine) && LIST_PREFIX.containsMatchIn(firstLine)
        return if (continuesList) "\n" else "\n\n"
    }

    companion object {
        private val LINE_BREAK = Regex("\r\n|[\n\u000B\u000C\r\u0085\u2028\u2029]")
        private val LIST_PREFIX = Regex("""^\s*(?:[0-9]+(?:[.)]\s+|[、）])|[-*+]\s+|•)""")
    }
}

data class TranscriptChunk(
    val index: Int,
    val text: String,
    val precedingContext: String?,
    val leadingSeam: ChunkSeamKind? = null,
    val trailingSeam: ChunkSeamKind? = null,
)

object TranscriptChunker {
    private val continuationPrefixes = listOf(
        "因为", "所以", "但是", "但", "而且", "然后", "开始", "并且", "或者", "还有", "以及",
        "就是", "也就是", "也就是说", "是", "而", "不过", "其实", "甚至", "同时", "另外",
        "不对", "说错了", "我改一下", "更正一下", "准确地说", "重新说", "应该改成", "我的意思是",
        "第二", "第三", "第四", "其次", "最后"
    )
    private val trailingLeadInSuffixes = listOf("来说。", "的话。", "就是。", "那个。", "只有。", "包括。")

    // Keep the original whitespace until all bucket and orphan-tail merges are complete.
    private class Unit(var text: String, var trailingSeam: ChunkSeamKind?) {
        fun append(next: Unit) { text += next.text; trailingSeam = next.trailingSeam }
        fun copy() = Unit(text, trailingSeam)
    }

    /** Splits long transcripts into balanced sentence-aligned chunks for concurrent polishing. */
    @JvmStatic @JvmOverloads
    fun split(rawText: String, thresholdChars: Int = 1800, targetChars: Int = 850): List<TranscriptChunk> {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return emptyList()
        val count = Graphemes.count(trimmed)
        if (thresholdChars <= 0 || count < thresholdChars) return listOf(TranscriptChunk(0, trimmed, null))

        val safeTarget = maxOf(200, targetChars)
        val desiredCount = maxOf(2, Math.round(count.toDouble() / safeTarget.toDouble()).toInt())
        val balancedTarget = maxOf(200, (count + desiredCount - 1) / desiredCount)
        val softSlackTarget = (balancedTarget.toDouble() * 1.32).toInt()

        val units = splitIntoUnits(trimmed, (balancedTarget.toDouble() * 1.25).toInt())
        if (units.size <= 1) return listOf(TranscriptChunk(0, trimmed, null))

        val buckets = ArrayList<Unit>()
        var current = units[0].copy()
        for (unit in units.drop(1)) {
            val projected = Graphemes.count(current.text) + Graphemes.count(unit.text)
            if (projected > balancedTarget) {
                val riskySeam = startsWithContinuation(unit.text) || endsWithLeadIn(current.text)
                if (!riskySeam || projected > softSlackTarget) {
                    buckets.add(current)
                    current = unit.copy()
                    continue
                }
            }
            current.append(unit)
        }
        buckets.add(current)

        val minTrailingChars = minOf(220, maxOf(120, balancedTarget / 3))
        if (buckets.size >= 2 && Graphemes.count(buckets.last().text) < minTrailingChars) {
            val tail = buckets.removeAt(buckets.lastIndex)
            buckets.last().append(tail)
        }

        return buckets.mapIndexed { idx, bucket ->
            val previous = if (idx > 0) buckets[idx - 1] else null
            TranscriptChunk(
                idx, bucket.text.trim(),
                previous?.let { tailContext(it.text, 130) },
                previous?.trailingSeam, bucket.trailingSeam
            )
        }
    }

    private fun startsWithContinuation(unit: String): Boolean {
        val t = unit.trim()
        return continuationPrefixes.any { t.startsWith(it) }
    }

    private fun endsWithLeadIn(text: String): Boolean {
        val t = text.trim()
        return trailingLeadInSuffixes.any { t.endsWith(it) }
    }

    private fun splitIntoUnits(text: String, maxUnitChars: Int): List<Unit> {
        val result = ArrayList<Unit>()
        for (sentence in splitByDelimiters(Unit(text, null), false)) {
            if (Graphemes.count(sentence.text) <= maxUnitChars) { result.add(sentence); continue }
            // Prefer weak punctuation before falling back to a bounded word-boundary search.
            for (part in splitByDelimiters(sentence, true)) {
                var rest = Graphemes.split(part.text)
                while (maxUnitChars < rest.size) {
                    val limit = maxUnitChars
                    var end = limit
                    if (!Graphemes.isWhitespace(rest[limit])) {
                        val from = maxOf(0, limit - 64)
                        val space = (limit - 1 downTo from).firstOrNull { Graphemes.isWhitespace(rest[it]) }
                        if (space != null) end = space
                    }
                    while (end < rest.size && Graphemes.isWhitespace(rest[end])) end++
                    if (end >= rest.size) break
                    result.add(Unit(rest.subList(0, end).joinToString(""), ChunkSeamKind.HARD_SLICE))
                    rest = rest.subList(end, rest.size)
                }
                result.add(Unit(rest.joinToString(""), part.trailingSeam))
            }
        }
        return result
    }

    private fun splitByDelimiters(unit: Unit, weak: Boolean): List<Unit> {
        val chars = Graphemes.split(unit.text)
        val parts = ArrayList<Unit>()
        var start = 0
        var i = 0
        while (i < chars.size) {
            val ch = chars[i]
            i += 1
            var seam: ChunkSeamKind
            if (weak) {
                if (ch !in WEAK) continue
                seam = ChunkSeamKind.CONTINUATION
            } else {
                val asciiEnd = ch in ASCII_END && (i == chars.size || Graphemes.isWhitespace(chars[i]))
                if (!(Graphemes.isNewline(ch) || ch in STRONG || asciiEnd)) continue
                seam = if (Graphemes.isNewline(ch)) ChunkSeamKind.NATURAL_PARAGRAPH else ChunkSeamKind.SENTENCE
            }
            // A newline following a full stop is one paragraph seam, not a separate blank unit.
            while (i < chars.size && Graphemes.isWhitespace(chars[i])) {
                if (Graphemes.isNewline(chars[i])) seam = ChunkSeamKind.NATURAL_PARAGRAPH
                i += 1
            }
            if (i == chars.size) break
            parts.add(Unit(chars.subList(start, i).joinToString(""), seam))
            start = i
        }
        parts.add(Unit(chars.subList(start, chars.size).joinToString(""), unit.trailingSeam))
        return parts
    }

    private val WEAK = setOf("，", "；", "、", ",", ";")
    private val STRONG = setOf("。", "！", "？")
    private val ASCII_END = setOf(".", "!", "?")

    private fun tailContext(previousChunk: String, maxChars: Int): String {
        val clean = previousChunk.trim()
        if (Graphemes.count(clean) <= maxChars) return clean
        val suffix = Graphemes.suffix(clean, maxChars)
        // Start cleanly after the first sentence/comma boundary if possible
        for (sep in listOf("。", "！", "？", "\n", "，", ", ")) {
            val at = suffix.indexOf(sep)
            if (at >= 0) {
                val candidate = suffix.substring(at + sep.length).trim()
                if (Graphemes.count(candidate) >= 24) return candidate
            }
        }
        return suffix
    }
}
