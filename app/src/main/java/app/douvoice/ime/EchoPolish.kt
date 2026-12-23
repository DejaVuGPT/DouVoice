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


/** Echo `OpenAICompatiblePolisher` logic over DouVoice's own HTTP transport and cancellation. */
object EchoPolisher {
    // Echo LLMConfig defaults.
    const val TEMPERATURE = 0.1
    const val MIN_CHARS_TO_POLISH = 4
    const val CHUNK_THRESHOLD = 1800
    const val CHUNK_TARGET = 850
    const val MAX_CONCURRENT_CHUNKS = 3
    const val RECENT_RAW_LIMIT = 120

    /** Sends one streamed chat completion and returns the concatenated visible content. */
    fun interface Transport { @Throws(Exception::class) fun send(body: JSONObject, call: PolishCall): String }

    class Settings @JvmOverloads constructor(
        @JvmField val model: String,
        @JvmField val vocab: Vocab = Vocab(),
        @JvmField val endpoint: String? = null,
        @JvmField val effort: String = PolishReasoning.DEFAULT,
        @JvmField val mode: OutputMode = OutputMode.POLISH,
        @JvmField val style: String = "",
    )

    class Result(@JvmField val text: String, @JvmField val skipped: Boolean, @JvmField val chunkCount: Int)

    /** Echo `ReasoningRequest`: send temperature only while reasoning is off or left to the provider. */
    @JvmStatic fun reasoningEnabled(effort: String?): Boolean =
        effort != null && effort != PolishReasoning.DEFAULT && effort != "none" && effort != "disabled"

    @JvmStatic @JvmOverloads
    fun buildRequestBody(
        settings: Settings, rawTranscript: String, activeApp: String?, precedingContext: String? = null,
        recentHistory: String? = null, leadingSeam: ChunkSeamKind? = null, trailingSeam: ChunkSeamKind? = null,
    ): JSONObject {
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", PromptBuilder.systemPrompt(settings.vocab.scoped(rawTranscript,precedingContext), settings.mode, settings.style)))
            .put(JSONObject().put("role", "user").put("content", PromptBuilder.userPrompt(
                rawTranscript, activeApp, precedingContext, recentHistory, leadingSeam, trailingSeam, settings.mode)))
        val body = JSONObject().put("model", settings.model).put("messages", messages).put("stream", true)
        if (!reasoningEnabled(settings.effort)) body.put("temperature", TEMPERATURE)
        val endpoint = settings.endpoint
        if (endpoint != null) {
            val host = try { URI(endpoint).host } catch (_: Exception) { null }
            PolishReasoning.apply(body, host, Net.isGo(endpoint), settings.model, settings.effort)
        }
        return body
    }

    @JvmStatic @Throws(Exception::class)
    fun polish(rawTranscript: String, activeApp: String?, recentHistory: String?, settings: Settings,
               call: PolishCall, transport: Transport): Result {
        call.checkOpen()
        val trimmed = rawTranscript.trim()
        if (trimmed.isEmpty()) return Result("", true, 1)
        if (settings.mode == OutputMode.POLISH && Graphemes.count(trimmed,4) < MIN_CHARS_TO_POLISH)
            return Result(trimmed, true, 1)

        val chunks = TranscriptChunker.split(trimmed, CHUNK_THRESHOLD, CHUNK_TARGET)
        call.plan(chunks.size,settings.effort)
        if (chunks.size == 1) {
            val text = polishSingleChunk(chunks[0], activeApp,
                if (settings.mode == OutputMode.POLISH) recentHistory else null, settings, call, transport)
            return Result(text, false, 1)
        }

        val ordered = arrayOfNulls<String>(chunks.size)
        val pool = Executors.newFixedThreadPool(maxOf(1, minOf(MAX_CONCURRENT_CHUNKS, chunks.size))) { r ->
            Thread(r, "echo-polish-chunk").apply { isDaemon = true }
        }
        val done = ExecutorCompletionService<Pair<Int, String>>(pool)
        val tasks = ArrayList<Future<Pair<Int, String>>>()
        val children = ArrayList<PolishCall>()
        try {
            for (chunk in chunks) {
                val child = call.child(); children.add(child)
                tasks.add(done.submit { chunk.index to polishSingleChunk(chunk, activeApp, null, settings, child, transport) })
            }
            repeat(chunks.size) {
                val (idx, text) = try { done.take().get() } catch (e: ExecutionException) { throw (e.cause as? Exception ?: e) }
                call.checkOpen()
                ordered[idx] = text
            }
        } finally {
            tasks.forEach { it.cancel(true) }
            pool.shutdownNow()
            children.forEach { call.remove(it) }
        }
        call.checkOpen()
        // Each result is already trimmed. Never drop a slot and shift the seams.
        if (ordered.any { it.isNullOrEmpty() }) throw EchoPolishError.EmptyResponse()
        val results = ordered.map { it!! }
        val combined = StringBuilder(results[0])
        for (i in 1 until results.size) {
            val seam = chunks[i].leadingSeam ?: ChunkSeamKind.SENTENCE
            combined.append(seam.separator(results[i - 1], results[i], settings.mode))
            combined.append(results[i])
        }
        return Result(combined.toString(), false, chunks.size)
    }

    private fun polishSingleChunk(chunk: TranscriptChunk, activeApp: String?, recentHistory: String?,
                                  settings: Settings, call: PolishCall, transport: Transport): String {
        call.checkOpen()
        val detector = ContextLeakDetector(chunk, recentHistory)
        val refs=ReferenceGuard(chunk.text,settings.vocab,chunk.precedingContext,recentHistory,activeApp)
        var retry = false
        while (true) {
            call.checkOpen()
            val cleaned = requestChunk(chunk, activeApp, recentHistory, settings, call, transport, retry)
            call.checkOpen()
            // Both attempts are checked against the same original references.
            val added=refs.suspect(cleaned)
            if (!detector.detectsLeak(cleaned) && !added) return cleaned
            if (retry) {
                if(added)throw EchoPolishError.UnutteredTerms()
                throw EchoPolishError.ContextLeak()
            }
            retry = true
        }
    }

    private fun requestChunk(chunk: TranscriptChunk, activeApp: String?, recentHistory: String?, settings: Settings,
                             call: PolishCall, transport: Transport, withoutContext: Boolean): String {
        val body = buildRequestBody(
            if(withoutContext)Settings(settings.model,Vocab(),settings.endpoint,settings.effort,settings.mode,"")else settings, chunk.text,
            null, // app names are not transcript content
            if (withoutContext) null else chunk.precedingContext,
            if (withoutContext) null else recentHistory,
            chunk.leadingSeam, chunk.trailingSeam,
        )
        val collected = PolishRetry.run(body, call, transport)
        call.checkOpen()
        val cleaned = stripWrappingTranscriptTags(collected).trim()
        if (cleaned.isEmpty()) throw EchoPolishError.EmptyResponse()
        return cleaned
    }

    @JvmStatic fun stripWrappingTranscriptTags(text: String): String {
        var result = text.trim()
        if (result.startsWith("<transcript>") && result.endsWith("</transcript>") &&
            result.length >= "<transcript></transcript>".length)
            result = result.substring("<transcript>".length, result.length - "</transcript>".length)
        return result
    }
}

/**
 * DouVoice entry point: Echo's polish, then Echo's RecordingPipeline outcome
 * (skipped -> raw; failure -> raw, as with Echo's default fallbackToRawOnPolishError = true).
 */
internal object EchoPolish {
    fun interface Edit { @Throws(Exception::class) fun send(body: JSONObject, call: PolishCall): String }

    @JvmStatic fun run(raw: String, enabled: Boolean, configured: Boolean, activeApp: String?, recent: String?,
                       settings: EchoPolisher.Settings, call: PolishCall, edit: Edit): PolishResult {
        val trimmed = raw.trim()
        if (!enabled) return PolishResult(raw, "未启用润色 · 转写原文", VoiceJournal.Reason.POLISH_OFF, 0)
        if (trimmed.isEmpty() || Graphemes.count(trimmed,4) < EchoPolisher.MIN_CHARS_TO_POLISH)
            return PolishResult(trimmed.ifEmpty { raw }, "短句未送 AI · 转写原文", VoiceJournal.Reason.SHORT_REPLY, 0)
        if (!configured) return PolishResult("", "润色配置不完整 · 原文已保存，未填入", VoiceJournal.Reason.POLISH_SETTINGS, 0, false, raw)
        // Echo passes recent history only for a short single dictation in the same window session.
        val history = if (Graphemes.count(trimmed,EchoPolisher.RECENT_RAW_LIMIT+1) <= EchoPolisher.RECENT_RAW_LIMIT) recent else null
        return try {
            val result = EchoPolisher.polish(trimmed, activeApp, history, settings, call) { body, c -> edit.send(body, c) }
            if (result.skipped) PolishResult(result.text, "短句未送 AI · 转写原文", VoiceJournal.Reason.SHORT_REPLY, 0)
            else if (result.text == trimmed) PolishResult(result.text, "AI 返回原文 · 未改写", VoiceJournal.Reason.POLISH_UNCHANGED, 0)
            else PolishResult(result.text, "AI 润色完成" + if (result.chunkCount > 1) " · ${result.chunkCount} 段并行" else "",
                VoiceJournal.Reason.POLISH_APPLIED, 0)
        } catch (e: Exception) {
            val why = when (e) {
                is Net.IncompletePolish -> VoiceJournal.Reason.POLISH_INCOMPLETE
                is EchoPolishError.EmptyResponse -> VoiceJournal.Reason.EMPTY_RESPONSE
                is EchoPolishError.UnutteredTerms -> VoiceJournal.Reason.UNUTTERED_TERMS
                is EchoPolishError -> VoiceJournal.Reason.RESPONSE
                else -> VoiceJournal.from(e)
            }
            PolishResult("", "润色失败 · 原文已保存，未填入 · " + PolishResult.reason(e), why, VoiceJournal.code(e), false, raw)
        } finally { call.cancelChildren() }
    }

    const val TRANSLATE_NOT_READY = "英文直译需要先开启 AI 润色并配置好接口、Key 和模型"

    /**
     * Echo 1.5.0 English output: straight from the transcript, one LLM call per chunk, no minimum
     * length, no recent history. A failure never fills Chinese: nothing is filled, the raw
     * transcript stays recoverable, and the status says why.
     */
    @JvmStatic fun translate(raw: String, enabled: Boolean, configured: Boolean, activeApp: String?,
                             settings: EchoPolisher.Settings, call: PolishCall, edit: Edit): PolishResult {
        val trimmed = raw.trim()
        fun noFill(status: String, why: VoiceJournal.Reason, code: Int) =
            PolishResult("", status, why, code, false, trimmed.ifEmpty { null }, true)
        if (trimmed.isEmpty()) return noFill("未识别到有效文字 · 未填入", VoiceJournal.Reason.EMPTY_TRANSCRIPT, 0)
        if (!enabled || !configured) return noFill("$TRANSLATE_NOT_READY · 未填入", VoiceJournal.Reason.POLISH_SETTINGS, 0)
        val english = if (settings.mode == OutputMode.TRANSLATE_TO_ENGLISH) settings else
            EchoPolisher.Settings(settings.model, settings.vocab, settings.endpoint, settings.effort, OutputMode.TRANSLATE_TO_ENGLISH)
        return try {
            val result = EchoPolisher.polish(trimmed, activeApp, null, english, call) { body, c -> edit.send(body, c) }
            if (result.text.isBlank()) throw EchoPolishError.EmptyResponse()
            if (result.text == trimmed) PolishResult(result.text, "英文直译完成 · 与原文相同", VoiceJournal.Reason.POLISH_UNCHANGED, 0, true, null, true)
            else PolishResult(result.text, "英文直译完成" + if (result.chunkCount > 1) " · ${result.chunkCount} 段并行" else "",
                VoiceJournal.Reason.POLISH_APPLIED, 0, true, null, true)
        } catch (e: Exception) {
            val why = when (e) {
                is Net.IncompletePolish -> VoiceJournal.Reason.POLISH_INCOMPLETE
                is EchoPolishError.EmptyResponse -> VoiceJournal.Reason.EMPTY_RESPONSE
                is EchoPolishError.UnutteredTerms -> VoiceJournal.Reason.UNUTTERED_TERMS
                is EchoPolishError -> VoiceJournal.Reason.RESPONSE
                else -> VoiceJournal.from(e)
            }
            noFill("英文直译失败 · 未填入 · " + PolishResult.reason(e), why, VoiceJournal.code(e))
        } finally { call.cancelChildren() }
    }
}

/**
 * Echo `RecentHistoryContext`, in memory only: the last two polished drafts of the same verified
 * input session within 180 s, each flattened to one line, at most 200 characters.
 */
internal class EchoRecent {
    private var identity: String? = null
    private val items = ArrayDeque<Pair<Long, String>>()
    fun clear() { identity = null; items.clear() }
    private fun verify(key: String?, now: Long): Boolean {
        if (key != identity) { clear(); identity = key }
        while (items.isNotEmpty() && (now - items.first().first < -5_000 || now - items.first().first > LIFETIME_MS)) items.removeFirst()
        return key != null
    }
    fun read(key: String?, now: Long): String? {
        if (!verify(key, now)) return null
        val matched = items.reversed().map { it.second }.take(2)
        if (matched.isEmpty()) return null
        val combined = matched.reversed().joinToString("\n")
        if (Graphemes.count(combined) <= 200) return combined
        val suffix = Graphemes.suffix(combined, 200)
        for (sep in listOf("\n", "。", "！", "？", "，", ", ")) {
            val at = suffix.indexOf(sep)
            if (at >= 0) {
                val candidate = suffix.substring(at + sep.length).trim()
                if (Graphemes.count(candidate) >= 40) return candidate
            }
        }
        return suffix.trim()
    }
    fun remember(key: String?, now: Long, text: String) {
        if (!verify(key, now)) return
        val flat = text.split(Regex("""\s+""")).filter { it.isNotEmpty() }.joinToString(" ")
        if (flat.isEmpty()) return
        while (items.size >= 20) items.removeFirst()
        items.addLast(now to flat)
    }
    private companion object { const val LIFETIME_MS = 180_000L }
}
