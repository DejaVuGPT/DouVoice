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


class ContextLeakDetector(chunk: TranscriptChunk, recentHistory: String?) {
    private val references: List<NormalizedText>
    private val hasTrailingSeam = chunk.trailingSeam != null
    private val sourceRuns: Set<List<String>>

    init {
        // PromptBuilder uses one or the other. Recent history is one line per entry.
        val preceding = chunk.precedingContext?.trim().orEmpty()
        val parts = if (preceding.isEmpty())
            (recentHistory ?: "").split(Regex("\r\n|[\n\r\u000B\u000C\u0085\u2028\u2029]")).filter { it.isNotEmpty() }
        else listOf(preceding)
        references = parts.map { NormalizedText(it) }.filter { it.characters.size >= MINIMUM_LENGTH }
        sourceRuns = if (references.isEmpty()) emptySet() else
            runs(Graphemes.split(fold(chunk.text)).filter { Graphemes.isLetter(it) || Graphemes.isNumber(it) }).toHashSet()
    }

    fun detectsLeak(output: String): Boolean {
        if (references.isEmpty()) return false
        val text = NormalizedText(output)
        if (text.characters.size < MINIMUM_LENGTH) return false
        for (reference in references) {
            for (start in text.starts) {
                if (text.characters.size - start < MINIMUM_LENGTH) continue
                if (unsupported(text, start, reference)) return true
            }
            if (hasTrailingSeam && unsupported(text, 0, reference, atEnd = true)) return true
        }
        return false
    }

    private fun unsupported(output: NormalizedText, start: Int, reference: NormalizedText, atEnd: Boolean = false): Boolean {
        val range = reference.longestMatch(output.characters, start, atEnd)
        val length = range.last - range.first + 1
        if (range.isEmpty() || length < MINIMUM_LENGTH) return false
        val offset = if (atEnd) output.characters.size - length else start
        if (reference.isIdentifier(range) || output.isIdentifier(offset until offset + length)) return false
        val fragment = reference.characters.subList(range.first, range.last + 1)
        if (fragment.all { Graphemes.isNumber(it) }) return false
        val han = fragment.count { Graphemes.isIdeographic(it) }
        val minimumGap: Int
        if (han >= 12) minimumGap = 16
        else {
            if (length < 40 || reference.words.count { it.first >= range.first && it.last <= range.last } < 6 ||
                fragment.count { Graphemes.isAscii(it) && Graphemes.isLetter(it) } * 2 < length) return false
            minimumGap = 24
        }
        // Union exact runs supported by this chunk, not by the whole transcript.
        var covered = 0; var end = 0; var longestGap = 0
        for ((s, run) in runs(fragment).withIndex()) {
            if (run !in sourceRuns) continue
            longestGap = maxOf(longestGap, s - end)
            covered += s + RUN_LENGTH - maxOf(s, end)
            end = s + RUN_LENGTH
        }
        longestGap = maxOf(longestGap, length - end)
        return covered * 10 < length * 7 && longestGap >= minimumGap
    }

    private class NormalizedText(text: String) {
        val characters = ArrayList<String>()
        val starts = ArrayList<Int>()
        val words = ArrayList<IntRange>()
        private val identifiers = ArrayList<IntRange>()

        init {
            for (line in fold(text).split(Regex("\r\n|[\n\r\u000B\u000C\u0085\u2028\u2029]"))) {
                val g = Graphemes.split(line)
                val firstIdx = g.indexOfFirst { !Graphemes.isWhitespace(it) }
                if (firstIdx < 0) continue
                val first = g.subList(firstIdx, g.size)
                starts.add(characters.size)
                // Also check after an optional numbered list marker at the start of a line.
                val digits = first.takeWhile { Graphemes.isNumber(it) }.size
                if (digits > 0 && digits < first.size && first[digits] in listOf(".", "、", ")")) starts.add(characters.size + digits)
                // Preserve word and code-token boundaries before removing punctuation.
                val tokens = ArrayList<List<String>>(); var cur = ArrayList<String>()
                for (ch in first) {
                    if (Graphemes.isWhitespace(ch) || ch in TOKEN_BREAKS) { if (cur.isNotEmpty()) tokens.add(cur); cur = ArrayList() }
                    else cur.add(ch)
                }
                if (cur.isNotEmpty()) tokens.add(cur)
                for (token in tokens) {
                    val s = characters.size
                    characters.addAll(token.filter { Graphemes.isLetter(it) || Graphemes.isNumber(it) })
                    val range = s until characters.size
                    val joined = token.joinToString("")
                    val ideographic = joined.codePoints().anyMatch { Character.isIdeographic(it) }
                    if (!ideographic && (token.any { it == "/" || it == "\\" || it == "_" } || joined.contains("::")))
                        identifiers.add(range)
                    else if (token.any { Graphemes.isAscii(it) && Graphemes.isLetter(it) }) words.add(range)
                }
            }
        }

        fun isIdentifier(range: IntRange) = identifiers.any { range.first >= it.first && range.last <= it.last && !it.isEmpty() }

        // Only extend a match from an output boundary. Prefer the maximal fragment.
        fun longestMatch(output: List<String>, outStart: Int, atEnd: Boolean): IntRange {
            val outCount = output.size - outStart
            var bestStart = 0; var bestLen = 0
            for (offset in characters.indices) {
                val limit = minOf(characters.size - offset, outCount)
                if (limit <= bestLen) break
                var length = 0
                while (length < limit) {
                    val i = if (atEnd) characters.size - 1 - offset - length else offset + length
                    val j = if (atEnd) output.size - 1 - length else outStart + length
                    if (characters[i] != output[j]) break
                    length += 1
                }
                if (length > bestLen) {
                    bestStart = if (atEnd) characters.size - offset - length else offset
                    bestLen = length
                }
            }
            return bestStart until bestStart + bestLen
        }
    }

    companion object {
        private const val MINIMUM_LENGTH = 24
        private const val RUN_LENGTH = 6
        private val TOKEN_BREAKS = setOf("，", "。", "！", "？", "；", ",", ";", "!", "?")
        private fun fold(text: String) = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase()
        private fun runs(chars: List<String>): List<List<String>> =
            if (chars.size < RUN_LENGTH) emptyList() else (0..chars.size - RUN_LENGTH).map { chars.subList(it, it + RUN_LENGTH) }
    }
}
