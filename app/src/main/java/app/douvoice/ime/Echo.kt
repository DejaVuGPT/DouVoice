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
    @JvmField val done = CountDownLatch(1)
    @JvmField val text = StringBuilder()
    @JvmField val seen: MutableSet<String> = HashSet()
    class Rejected : IOException()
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
            else Net.valid(url) && model.trim { it <= ' ' }.isNotEmpty()

        @JvmStatic @Throws(JSONException::class)
        fun event(type: String): JSONObject = JSONObject().put("type", type).put("event_id", "evt_" + UUID.randomUUID())

        @JvmStatic @Throws(JSONException::class)
        fun update(words: String): JSONObject {
            val session = JSONObject().put("modalities", JSONArray().put("text"))
                .put("input_audio_format", "pcm").put("sample_rate", 16000)
                .put("turn_detection", JSONObject().put("type", "server_vad").put("threshold", 0.2).put("silence_duration_ms", 800))
            val trimmed = words.trim { it <= ' ' }
            if (trimmed.isNotEmpty()) session.put("input_audio_transcription", JSONObject().put("corpus",
                JSONObject().put("text", Net.trimTo(trimmed, 3000))))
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
            when (message.getString("type")) {
                "session.created" -> if (!webSocket.send(update(vocab).toString())) throw IOException()
                "session.updated" -> ready.countDown()
                "conversation.item.input_audio_transcription.completed" -> {
                    val id = message.optString("item_id", "")
                    if (id.isEmpty() || seen.add(id)) {
                        this.text.append(message.getString("transcript"))
                        val callback = preview
                        if (!finishing) callback?.accept(this.text.toString())
                    }
                }
                "session.finished" -> if (finishing) done.countDown() else fail(IOException("early finish"))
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
        if (end && !ready.await(9, TimeUnit.SECONDS)) throw SocketTimeoutException()
        failure?.let { throw it }
        if (ready.count > 0) return
        while (sent < length) {
            failure?.let { throw it }
            val next = minOf(sent + 3200, length)
            val chunk = Base64.getEncoder().encodeToString(read(sent, next - sent))
            if (!socket.send(event("input_audio_buffer.append").put("audio", chunk).toString())) throw IOException()
            sent = next
        }
    }
    @Throws(Exception::class)
    fun finish(pcm: ByteArray, length: Int): String =
        finishFrom(length) { offset, count -> pcm.copyOfRange(offset, offset + count) }

    internal fun finishFrom(length: Int, read: (Int, Int) -> ByteArray): String {
        flushFrom(length, true, read)
        finishing = true
        if (!socket.send(event("session.finish").toString())) throw IOException("ASR connection closed")
        done.await()
        failure?.let { throw it }
        return text.toString().trim { it <= ' ' }
    }
    override fun close() {
        socket.cancel()
        fail(IOException())
    }
}
