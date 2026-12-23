package app.douvoice.ime

import java.io.Closeable
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.function.Consumer
import okhttp3.*
import org.json.*

class Echo @JvmOverloads constructor(key: String, model: String, @JvmField val vocab: String, factory: WebSocket.Factory = Net.CLIENT) : WebSocketListener(), Closeable {
    @JvmField val ready = CountDownLatch(1)
    @Volatile private var progress=0L
    private val connectAt=Net.monotonicMs()
    private var queueProgressAt=connectAt
    private var previousQueue=0L
    @Volatile internal var finalizedText=""
    @Volatile private var finishSent=false
    internal var finishIdleMs=15000L
    @JvmField val done = CountDownLatch(1)
    @JvmField val text = StringBuilder()
    private var partial = ""
    private var stash = ""
    private var partialId = ""
    private fun complete(value: String) {
        val segment = value.trim().ifEmpty { (partial + stash).trim() }
        partial = ""; stash = ""; partialId = ""
        if (segment.isEmpty()) return
        fun latin(c: Char?) = c != null && (c in 'A'..'Z' || c in 'a'..'z')
        if (latin(text.lastOrNull()) && latin(segment.first())) text.append(' ')
        text.append(segment)
        finalizedText=text.toString()
    }
    @JvmField val seen: MutableSet<String> = HashSet()
    class Rejected : IOException()
    class UnexpectedFinish:java.net.ProtocolException("unexpected_finish")
    @JvmField @Volatile var preview: Consumer<String>? = null
    @JvmField @Volatile var finishing = false
    @JvmField @Volatile var failure: IOException? = null
    @JvmField val socket: WebSocket = factory.newWebSocket(Request.Builder().url("$URL?model=$model")
        .header("Authorization", "Bearer $key").header("OpenAI-Beta", "realtime=v1").build(), this)

    companion object {
        const val URL = "wss://dashscope.aliyuncs.com/api-ws/v1/realtime"
        const val MODEL = "qwen3-asr-flash-realtime"

        @JvmStatic fun valid(url: String?, model: String, key: String): Boolean =
            if (URL == url) model.matches(Regex("[a-zA-Z0-9._-]+")) && key.matches(Regex("[!-~]+"))
            else Net.valid(url) && model.trim { it <= ' ' }.isNotEmpty() && !model.any{it.isISOControl()} && !key.any{it.isISOControl()}

        @JvmStatic @Throws(JSONException::class)
        fun event(type: String): JSONObject = JSONObject().put("type", type).put("event_id", "evt_" + UUID.randomUUID())

        @JvmStatic @Throws(JSONException::class)
        fun update(words: String): JSONObject {
            val session = JSONObject().put("modalities", JSONArray().put("text"))
                .put("input_audio_format", "pcm").put("sample_rate", 16000)
                .put("turn_detection", JSONObject().put("type", "server_vad").put("threshold", 0.2).put("silence_duration_ms", 800))
            val trimmed = Vocab.parse(words).asrCorpusText()
            if (trimmed.isNotEmpty()) session.put("input_audio_transcription", JSONObject().put("corpus",
                JSONObject().put("text", trimmed)))
            return event("session.update").put("session", session)
        }
    }
    fun fail(error: IOException) {
        failure = error
        ready.countDown()
        done.countDown()
    }
    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        if (response == null) {
            fail(t as? IOException ?: IOException())
            return
        }
        try {
            val delay = response.header("Retry-After")
            fail(Net.HttpError(response.code(), delay != null && !delay.trim { it <= ' ' }.matches(Regex("0+"))))
        } finally {
            if (response.body() != null) response.close()
        }
    }
    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        if (done.count > 0) fail(IOException())
        webSocket.close(1000, null)
    }
    override fun onMessage(webSocket: WebSocket, text: String) {
        try {
            val message = JSONObject(text)
            if (message.getString("type").startsWith("conversation.item.input_audio_transcription.")) progress++
            when (message.getString("type")) {
                "session.created" -> if (!webSocket.send(update(vocab).toString())) throw IOException()
                "session.updated" -> ready.countDown()
                "conversation.item.input_audio_transcription.text",
                "conversation.item.input_audio_transcription.delta" -> {
                    val id = message.optString("item_id", "")
                    if (id !in seen) {
                        if (id.isNotEmpty() && partialId.isNotEmpty() && partialId != id) {
                            partial = ""; stash = ""
                        }
                        if (id.isNotEmpty()) partialId = id
                        if (message.getString("type").endsWith(".delta")) partial += message.getString("delta")
                        else { partial = message.getString("text"); stash = message.optString("stash","") }
                    }
                }
                "conversation.item.input_audio_transcription.completed" -> {
                    val id = message.optString("item_id", "")
                    if (id.isEmpty() || seen.add(id)) {
                        val final = message.getString("transcript")
                        if (id.isNotEmpty() && partialId.isNotEmpty() && id != partialId) {
                            val keep = Triple(partial,stash,partialId)
                            if (final.isNotBlank()) complete(final)
                            partial = keep.first; stash = keep.second; partialId = keep.third
                        } else complete(final)
                        val callback = preview
                        if (!finishing) callback?.accept(this.text.toString())
                    }
                }
                "session.finished" -> if (finishSent) { complete(""); done.countDown() } else fail(UnexpectedFinish())
                "error", "conversation.item.input_audio_transcription.failed" -> fail(Rejected())
            }
        } catch (e: Exception) {
            fail(IOException())
        }
    }
    @JvmField var sent = 0
    @Throws(Exception::class)
    fun flush(pcm: ByteArray, length: Int, end: Boolean) =
        flushFrom(length, end) { offset, count -> pcm.copyOfRange(offset, offset + count) }

    internal fun flushFrom(length: Int, end: Boolean, read: (Int, Int) -> ByteArray) {
        if (end && !ready.await(4,TimeUnit.SECONDS)) throw AsrStalled("ready_timeout")
        failure?.let { throw it }
        if(ready.count>0) {
            if(length>0 && Net.monotonicMs()-connectAt>=2500) throw AsrStalled("connect_timeout")
            return
        }
        checkQueue()
        while (sent < length) {
            failure?.let { throw it }
            val next = minOf(sent + 3200, length)
            val chunk = Base64.getEncoder().encodeToString(read(sent, next - sent))
            if (!socket.send(event("input_audio_buffer.append").put("audio", chunk).toString())) throw IOException()
            sent = next
            checkQueue()
        }
    }
    private fun checkQueue() {
        val queued=socket.queueSize()
        val now=Net.monotonicMs()
        if(queued==0L || queued<previousQueue || previousQueue==0L) queueProgressAt=now
        else if(now-queueProgressAt>=3000) throw AsrStalled("send_stalled")
        previousQueue=queued
    }
    class AsrStalled(val phase:String):SocketTimeoutException(phase)
    @Throws(Exception::class)
    fun finish(pcm: ByteArray, length: Int): String =
        finishFrom(length) { offset, count -> pcm.copyOfRange(offset, offset + count) }

    internal fun finishFrom(length: Int, read: (Int, Int) -> ByteArray): String {
        flushFrom(length, true, read)
        finishing = true
        // 320 ms of PCM16 silence, queued immediately without delaying the UI.
        val tail = Base64.getEncoder().encodeToString(ByteArray(10240))
        if (!socket.send(event("input_audio_buffer.append").put("audio",tail).toString())) throw IOException("ASR tail rejected")
        finishSent=true
        if (!socket.send(event("session.finish").toString())) throw IOException("ASR connection closed")
        // Only bound the final acknowledgement. Recording itself has no timer.
        var last=progress
        while (!done.await(finishIdleMs,TimeUnit.MILLISECONDS)) {
            val next=progress
            if(last==next) throw AsrStalled("finish_ack_timeout")
            last=next
        }
        failure?.let { throw it }
        return text.toString().trim { it <= ' ' }
    }
    override fun close() {
        socket.cancel()
        fail(IOException())
    }
}
