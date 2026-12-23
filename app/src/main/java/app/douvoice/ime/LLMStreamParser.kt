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


/** Echo `PolishError` cases that DouVoice's existing HTTP errors do not already cover. */
open class EchoPolishError(message: String) : IOException(message) {
    class UnutteredTerms : EchoPolishError("检测到疑似新增未口述术语，已保留原始转写，未填字")
    class ContextLeak : EchoPolishError("检测到疑似上下文重复，已丢弃模型输出")
    class EmptyResponse : EchoPolishError("LLM 接口未返回有效文本")
    class ServiceError : EchoPolishError("模型服务返回错误，请检查配置或稍后再试")
    private companion object { private const val serialVersionUID = 1L }
}

/** Echo `SSEChunkParser`: OpenAI-compatible streamed or whole chat completion payloads. */
object SSEChunkParser {
    sealed class Event {
        data class Delta(val text: String, val terminal:Boolean=false) : Event()
        object Done : Event()
        object Ignore : Event()
    }

    @Throws(java.io.IOException::class)
    @JvmStatic fun firstChoice(payload: String): JSONObject? {
        val json = try { JSONObject(payload) } catch (_: Exception) { throw EchoPolishError.EmptyResponse() }
        if (json.has("error") && !json.isNull("error")) {
            // A gateway may echo request headers or dictated text. Never propagate the payload.
            throw EchoPolishError.ServiceError()
        }
        val choices = json.optJSONArray("choices") ?: return null
        val first = choices.optJSONObject(0) ?: return null
        // Some streaming providers serialize an unset finish reason as "" instead of null.
        if (first.has("finish_reason") && !first.isNull("finish_reason")) {
            val value = first.opt("finish_reason")
            if (value !is String || !(value.isEmpty() || value == "stop")) throw Net.IncompletePolish()
        }
        return first
    }

    @Throws(java.io.IOException::class)
    @JvmStatic fun parse(line: String): Event {
        val trimmed = line.trim()
        if (!trimmed.startsWith("data:")) return Event.Ignore
        val payload = trimmed.substring(5).trim()
        if (payload == "[DONE]") return Event.Done
        if (payload.isEmpty()) return Event.Ignore
        val first = firstChoice(payload) ?: return Event.Ignore
        val terminal = first.optString("finish_reason") == "stop"
        val delta = first.optJSONObject("delta")?.opt("content") as? String
        val whole = first.optJSONObject("message")?.opt("content") as? String
        return when {
            !delta.isNullOrEmpty() -> Event.Delta(delta, terminal)
            whole != null -> Event.Delta(whole, true)
            terminal -> Event.Done
            else -> Event.Ignore
        }
    }

    /** A whole (non-SSE) JSON chat completion. */
    @Throws(java.io.IOException::class)
    @JvmStatic fun wholeContent(body: String): String {
        val message = firstChoice(body)?.optJSONObject("message") ?: return ""
        return if (message.opt("content") is String) message.getString("content") else ""
    }
}
