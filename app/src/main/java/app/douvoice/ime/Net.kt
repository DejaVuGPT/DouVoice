package app.douvoice.ime

import org.json.*
import java.io.*
import java.net.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLException
import okhttp3.*

object Net {
    @JvmStatic fun valid(s: String?): Boolean = try {
        val u = URI(s)
        "https".equals(u.scheme, ignoreCase = true) && u.host != null && u.userInfo == null && u.fragment == null
    } catch (e: Exception) { false }

    /** One process-wide client for HTTPS and realtime upgrades. Turn off library retries so the budget is explicit. */
    @JvmField val CLIENT: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .connectTimeout(9, TimeUnit.SECONDS).readTimeout(18, TimeUnit.SECONDS).writeTimeout(9, TimeUnit.SECONDS)
        // OkHttp 3.14 can automatically replay a 503 with Retry-After: 0 despite disabled connection retries.
        .addNetworkInterceptor { chain ->
            val response = chain.proceed(chain.request())
            val delay = response.header("Retry-After")
            if (response.code() == 503 && delay != null && delay.trim { it <= ' ' }.matches(Regex("0+")))
                response.newBuilder().removeHeader("Retry-After").build()
            else response
        }.build()

    internal val LONG_ASR: OkHttpClient = CLIENT.newBuilder().readTimeout(120,TimeUnit.SECONDS).build()

    fun interface RetryObserver { fun onRetry(elapsedMs: Long) }

    @JvmStatic fun monotonicMs(): Long = TimeUnit.NANOSECONDS.toMillis(System.nanoTime())

    @JvmStatic @Throws(IOException::class)
    fun retryPause() {
        if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
        try {
            Thread.sleep(120)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException()
        }
    }

    class HttpError @JvmOverloads constructor(@JvmField val code: Int, @JvmField val deferred: Boolean = false, @JvmField val retryAfterMs:Long = 0) :
        IOException("Provider HTTP $code") {
        private companion object { private const val serialVersionUID = 1L }
    }

    @JvmStatic fun retryable(e: IOException): Boolean {
        if (Thread.currentThread().isInterrupted || e is SSLException || e is ProtocolException) return false
        if (e is HttpError) return !e.deferred && when (e.code) {
            408, 500, 502, 503, 504 -> true
            else -> false
        }
        return e is SocketTimeoutException || e is UnknownHostException || e is SocketException || e is EOFException
    }
    private fun sessionHeader(): String = "ses_" + UUID.randomUUID().toString().replace("-", "")

    @JvmStatic @JvmOverloads @Throws(Exception::class)
    fun request(endpoint: String, key: String, type: String, body: ByteArray, observer: RetryObserver?, client: OkHttpClient,
                probeTimeout: Int = 0, onCall: ((Call?) -> Unit)? = null): JSONObject {
        if (!valid(endpoint)) throw IOException("HTTPS required")
        val builder = Request.Builder().url(endpoint).header("Accept", "application/json")
            .post(RequestBody.create(MediaType.parse(type), body))
        if (isGo(endpoint)) builder.header("x-opencode-session", sessionHeader())
        if (key.trim { it <= ' ' }.isNotEmpty()) builder.header("Authorization", "Bearer $key")
        val request = builder.build()
        // A stopwatch sample measures one actual call, not an unbounded series of retries.
        return if (probeTimeout > 0) attempt(request, client, 262144, probeTimeout)
            else callJson(request, client, 262144, 0, observer, onCall)
    }

    @JvmStatic @Throws(Exception::class)
    fun getJson(endpoint: String, key: String): JSONObject {
        if (!valid(endpoint)) throw IOException("HTTPS required")
        val builder = Request.Builder().url(endpoint).header("Accept", "application/json")
        if (key.isNotEmpty()) builder.header("Authorization", "Bearer $key")
        return callJson(builder.build(), CLIENT, 2097152, 12000, null)
    }

    private fun callJson(request: Request, client: OkHttpClient, maxBytes: Int, timeout: Int, observer: RetryObserver?,
                         onCall: ((Call?) -> Unit)? = null): JSONObject {
        try {
            return attempt(request, client, maxBytes, timeout, onCall)
        } catch (first: IOException) {
            if (!retryable(first)) throw first
        }
        val started = monotonicMs()
        retryPause()
        return try {
            attempt(request, client, maxBytes, timeout, onCall)
        } finally {
            observer?.onRetry(maxOf(0, monotonicMs() - started))
        }
    }

    private fun readResult(input: InputStream, maxBytes: Int): ByteArray {
        return ByteArrayOutputStream().use { output ->
            val buffer = ByteArray(4096)
            while (true) {
                val count = input.read(buffer)
                if (count == -1) break
                if (output.size() + count > maxBytes) throw ResponseTooLarge()
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
    }

    private fun attempt(request: Request, client: OkHttpClient, maxBytes: Int, timeout: Int, onCall: ((Call?) -> Unit)? = null): JSONObject {
        if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
        val call = client.newCall(request)
        if (timeout > 0) call.timeout().timeout(timeout.toLong(), TimeUnit.MILLISECONDS)
        onCall?.invoke(call)
        try { call.execute().use { response ->
            if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
            if (!response.isSuccessful()) {
                val delay = response.header("Retry-After")
                throw HttpError(response.code(), delay != null && !delay.trim { it <= ' ' }.matches(Regex("0+")))
            }
            val body = response.body() ?: throw IOException("Empty response")
            body.byteStream().use { input ->
                val result = readResult(input, maxBytes)
                if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                return JSONObject(String(result, Charsets.UTF_8))
            }
        } } finally { onCall?.invoke(null) }
    }

    @JvmStatic @JvmOverloads @Throws(Exception::class)
    fun transcribe(endpoint: String, key: String, model: String, pcm: ByteArray, observer: RetryObserver? = null,
                   client: OkHttpClient = CLIENT, onCall: ((Call?) -> Unit)? = null): String {
        if ('\r' in model || '\n' in model || pcm.isEmpty() || pcm.size % 2 != 0) throw IOException("Invalid recording or model")
        val boundary = "DouVoice" + UUID.randomUUID().toString().replace("-", "")
        val data = ByteArrayOutputStream()
        for ((name, value) in arrayOf("model" to model, "language" to "zh")) {
            data.write(("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n").toByteArray(Charsets.UTF_8))
        }
        data.write(("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"dictation.wav\"\r\nContent-Type: audio/wav\r\n\r\n").toByteArray(Charsets.US_ASCII))
        data.write(wav(pcm))
        data.write(("\r\n--$boundary--\r\n").toByteArray(Charsets.US_ASCII))
        return request(endpoint, key, "multipart/form-data; boundary=$boundary", data.toByteArray(), observer, client, onCall=onCall)
            .getString("text").trim { it <= ' ' }
    }

    @JvmStatic fun wav(pcm: ByteArray): ByteArray {
        val audio = ByteBuffer.allocate(44 + pcm.size).order(ByteOrder.LITTLE_ENDIAN)
        audio.putInt(0x46464952).putInt(36 + pcm.size).putInt(0x45564157).putInt(0x20746d66).putInt(16)
        audio.putShort(1).putShort(1).putInt(16000).putInt(32000).putShort(2).putShort(16)
        audio.putInt(0x61746164).putInt(pcm.size).put(pcm)
        return audio.array()
    }

    @JvmStatic fun trimTo(s: String, n: Int): String = if (s.length > n) s.substring(0, n) else s
    /** Echo `PolishError.incompleteResponse`: finish_reason other than stop. */
    open class IncompletePolish : IOException("LLM 处理结果被截断或拦截")
    class InterruptedStream : IncompletePolish()
    class ResponseTooLarge : IOException("Response exceeds safety limit")

    const val GO_QWEN = "qwen3.8-flash"
    const val GO_DEEPSEEK = "deepseek-v4.1-flash"

    @JvmStatic fun isGo(endpoint: String?): Boolean = try {
        val uri = URI(endpoint)
        valid(endpoint) && "opencode.ai".equals(uri.host, ignoreCase = true) && uri.path.startsWith("/inference/go/")
    } catch (e: Exception) { false }

    @JvmStatic fun upgradedModel(endpoint: String?, previous: String): String =
        if (isGo(endpoint) && (isFastFlash(previous) || previous == "deepseek-v4.1-flash-fast")) GO_QWEN else previous
    @JvmStatic fun isFastFlash(model: String?): Boolean =
        model == "deepseek-v4.1-flash" || model == "deepseek-v4.1-flash-1214"

    // Preserve 0.1.27 Android URLConnection routing for text cleanup only.
    private val probeTimer = ScheduledThreadPoolExecutor(1) { runnable ->
        Thread(runnable, "polish-probe-deadline").apply { isDaemon = true }
    }.apply { removeOnCancelPolicy = true }

    /** Echo LLMConfig.timeoutSeconds (idle) and URLSession resource limit. */
    const val POLISH_IDLE_MS = 0
    const val POLISH_TOTAL_MS = 0
    private const val POLISH_RESPONSE_BYTES=4*1024*1024
    private const val POLISH_LINE_BYTES=1024*1024
    private fun retryAfter(value:String?):Long {
        if(value.isNullOrBlank()) return 0
        return value.toLongOrNull()?.coerceIn(0,86400)?.times(1000) ?: runCatching {
            maxOf(0L,java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z",java.util.Locale.US).parse(value)?.time?.minus(System.currentTimeMillis())?:0L)
        }.getOrDefault(0)
    }

    /**
     * One Echo chat-completion request: `stream: true`, `Accept: text/event-stream`.
     * SSE replies are read line by line; a plain JSON reply is read whole. Returns the visible content.
     * Never replays a POST after the body was handed off.
     */
    @JvmStatic @JvmOverloads @Throws(Exception::class)
    fun streamPolish(endpoint: String, key: String, body: JSONObject, call: PolishCall,
                     timeout: Int = POLISH_TOTAL_MS, attempt: Int = 0): String {
        if (!valid(endpoint)) throw IOException("HTTPS required")
        if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
        call.checkOpen()
        val bytes = body.toString().toByteArray(Charsets.UTF_8)
        val start = monotonicMs()
        val stageStart = call.stageClock()
        var handedOff = false
        var sending = -1L
        var responded = false
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        val expired = AtomicBoolean()
        val deadline = if (timeout > 0) probeTimer.schedule({
            expired.set(true)
            connection.disconnect()
        }, timeout.toLong(), TimeUnit.MILLISECONDS) else null
        try {
            call.attach(connection)
            if (isGo(endpoint)) connection.setRequestProperty("x-opencode-session", sessionHeader())
            connection.requestMethod = "POST"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = if (timeout > 0) minOf(9000, timeout) else 9000
            connection.readTimeout = if (timeout > 0) timeout else 0
            connection.useCaches=false
            connection.setRequestProperty("Cookie","")
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "text/event-stream")
            if (key.trim { it <= ' ' }.isNotEmpty()) connection.setRequestProperty("Authorization", "Bearer $key")
            connection.setFixedLengthStreamingMode(bytes.size)
            val stream = connection.outputStream
            handedOff = true
            call.stage(VoiceJournal.Step.CONNECT, stageStart)
            sending = call.stageClock()
            stream.use { call.checkOpen(); it.write(bytes) }
            val code = connection.responseCode
            responded = true
            call.stage(VoiceJournal.Step.RESPONSE_WAIT, sending)
            call.checkOpen()
            if (code / 100 != 2) {
                val wait=retryAfter(connection.getHeaderField("Retry-After"))
                throw HttpError(code,wait>0,wait)
            }
            val type = connection.contentType.orEmpty().lowercase(java.util.Locale.ROOT)
            connection.inputStream.use { input ->
                val out = if (type.contains("text/event-stream")) readSse(input, call)
                    else SSEChunkParser.wholeContent(String(readResult(input, POLISH_RESPONSE_BYTES), Charsets.UTF_8))
                if (expired.get()) throw SocketTimeoutException()
                if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                return out
            }
        } catch (e: IOException) {
            call.checkOpen()
            if (expired.get()) throw SocketTimeoutException()
            if (e is EchoPolishError || e is IncompletePolish || e is HttpError || e is ResponseTooLarge || e is SSLException || e is ProtocolException) throw e
            if (responded && e !is InterruptedIOException) throw InterruptedStream()
            if (!responded) call.failure(if(handedOff) VoiceJournal.Step.RESPONSE_WAIT else VoiceJournal.Step.CONNECT,
                if(handedOff) sending else stageStart, e)
            val used = monotonicMs() - start
            if (!PolishCall.retryBeforeWrite(e, handedOff, attempt,
                    if (timeout <= 0) Long.MAX_VALUE else timeout-used)) throw e
            deadline?.cancel(false)
            call.detach(connection)
            connection.disconnect()
            call.retry(used)
            retryPause()
            call.checkOpen()
            val remaining = if (timeout <= 0) timeout.toLong() else timeout - (monotonicMs() - start)
            if (timeout > 0 && remaining <= 0) throw SocketTimeoutException()
            return streamPolish(endpoint,key,body,call,remaining.toInt(),attempt+1)
        } finally {
            deadline?.cancel(false)
            call.detach(connection)
            connection.disconnect()
        }
    }

    /** Accept explicit completion only. EOF during a delta stream is not a successful draft. */
    @JvmStatic @Throws(IOException::class)
    fun readSse(input: InputStream, call: PolishCall? = null): String {
        val collected = StringBuilder()
        val pending = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var totalBytes=0
        fun consume(): Boolean {
            val event = SSEChunkParser.parse(pending.toString("UTF-8"))
            pending.reset()
            return when(event) {
                is SSEChunkParser.Event.Delta -> {
                    if (event.text.length > 262144 - collected.length) throw ResponseTooLarge()
                    collected.append(event.text)
                    event.terminal
                }
                SSEChunkParser.Event.Done -> true
                SSEChunkParser.Event.Ignore -> false
            }
        }
        while (true) {
            if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
            call?.checkOpen()
            val count = input.read(buffer)
            if (count == -1) break
            totalBytes+=count
            if(totalBytes>POLISH_RESPONSE_BYTES) throw ResponseTooLarge()
            var start = 0
            for (i in 0 until count) {
                if (buffer[i] == 10.toByte()) {
                    if(pending.size()+i-start>POLISH_LINE_BYTES) throw ResponseTooLarge()
                    pending.write(buffer,start,i-start)
                    if(consume()) return collected.toString()
                    start=i+1
                }
            }
            if(pending.size()+count-start>POLISH_LINE_BYTES) throw ResponseTooLarge()
            pending.write(buffer,start,count-start)
        }
        if(pending.size()>0 && consume()) return collected.toString()
        throw InterruptedStream()
    }

    /** Model speed test: one Echo polish request of the built-in sample, no vocab or history. */
    @JvmStatic @Throws(Exception::class)
    fun probePolish(endpoint: String, key: String, model: String, sample: String, effort: String): String {
        val call = PolishCall()
        return EchoPolisher.polish(sample, null, null, EchoPolisher.Settings(model, Vocab(), endpoint, effort), call) { body, c ->
            streamPolish(endpoint, key, body, c, ModelSpeed.LIMIT_MS)
        }.text
    }
}
