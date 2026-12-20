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

    class HttpError @JvmOverloads constructor(@JvmField val code: Int, @JvmField val deferred: Boolean = false) :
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
                probeTimeout: Int = 0): JSONObject {
        if (!valid(endpoint)) throw IOException("HTTPS required")
        val builder = Request.Builder().url(endpoint).header("Accept", "application/json")
            .post(RequestBody.create(MediaType.parse(type), body))
        if (isGo(endpoint)) builder.header("x-opencode-session", sessionHeader())
        if (key.trim { it <= ' ' }.isNotEmpty()) builder.header("Authorization", "Bearer $key")
        val request = builder.build()
        // A stopwatch sample measures one actual call, not an unbounded series of retries.
        return if (probeTimeout > 0) attempt(request, client, 262144, probeTimeout)
            else callJson(request, client, 262144, 0, observer)
    }

    @JvmStatic @Throws(Exception::class)
    fun getJson(endpoint: String, key: String): JSONObject {
        if (!valid(endpoint)) throw IOException("HTTPS required")
        val builder = Request.Builder().url(endpoint).header("Accept", "application/json")
        if (key.isNotEmpty()) builder.header("Authorization", "Bearer $key")
        return callJson(builder.build(), CLIENT, 2097152, 12000, null)
    }

    private fun callJson(request: Request, client: OkHttpClient, maxBytes: Int, timeout: Int, observer: RetryObserver?): JSONObject {
        try {
            return attempt(request, client, maxBytes, timeout)
        } catch (first: IOException) {
            if (!retryable(first)) throw first
        }
        val started = monotonicMs()
        retryPause()
        return try {
            attempt(request, client, maxBytes, timeout)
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
                if (output.size() + count > maxBytes) throw IOException("Large result")
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
    }

    private fun attempt(request: Request, client: OkHttpClient, maxBytes: Int, timeout: Int): JSONObject {
        if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
        val call = client.newCall(request)
        if (timeout > 0) call.timeout().timeout(timeout.toLong(), TimeUnit.MILLISECONDS)
        call.execute().use { response ->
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
        }
    }

    @JvmStatic @JvmOverloads @Throws(Exception::class)
    fun transcribe(endpoint: String, key: String, model: String, pcm: ByteArray, observer: RetryObserver? = null,
                   client: OkHttpClient = CLIENT): String {
        if ('\r' in model || '\n' in model || pcm.size !in 3200..1920000) throw IOException("Invalid recording or model")
        val boundary = "DouVoice" + UUID.randomUUID().toString().replace("-", "")
        val data = ByteArrayOutputStream()
        for ((name, value) in arrayOf("model" to model, "language" to "zh")) {
            data.write(("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n").toByteArray(Charsets.UTF_8))
        }
        data.write(("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"dictation.wav\"\r\nContent-Type: audio/wav\r\n\r\n").toByteArray(Charsets.US_ASCII))
        data.write(wav(pcm))
        data.write(("\r\n--$boundary--\r\n").toByteArray(Charsets.US_ASCII))
        return request(endpoint, key, "multipart/form-data; boundary=$boundary", data.toByteArray(), observer, client)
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
    open class ChangedNumber : IOException() {
        private companion object { private const val serialVersionUID = 1L }
    }
    class IncompletePolish : IOException()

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

    private fun directPolish(endpoint: String, key: String, type: String, body: ByteArray, timeout: Int, call: PolishCall? = null,
                             attempt: Int = 0): JSONObject {
        if (!valid(endpoint)) throw IOException("HTTPS required")
        if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
        call?.checkOpen()
        val start = monotonicMs()
        var handedOff = false
        var sending = 0L
        var responded = false
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        val expired = AtomicBoolean()
        val deadline = if (timeout > 0) probeTimer.schedule({
            expired.set(true)
            connection.disconnect()
        }, timeout.toLong(), TimeUnit.MILLISECONDS) else null
        try {
            call?.attach(connection)
            if (isGo(endpoint)) connection.setRequestProperty("x-opencode-session", sessionHeader())
            connection.requestMethod = "POST"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = if (timeout > 0) minOf(9000, timeout) else 9000
            connection.readTimeout = if (timeout > 0) timeout else PolishBudget.TIMEOUT_MS
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", type)
            connection.setRequestProperty("Accept", "application/json")
            if (key.trim { it <= ' ' }.isNotEmpty()) connection.setRequestProperty("Authorization", "Bearer $key")
            connection.setFixedLengthStreamingMode(body.size)
            val stream = connection.outputStream
            handedOff = true
            call?.stage(VoiceJournal.Step.CONNECT, start)
            sending = monotonicMs()
            stream.use { call?.checkOpen(); it.write(body) }
            val code = connection.responseCode
            responded = true
            call?.stage(VoiceJournal.Step.RESPONSE_WAIT, sending)
            call?.checkOpen()
            if (code / 100 != 2) throw HttpError(code)
            connection.inputStream.use { input ->
                val result = readResult(input, 262144)
                if (expired.get()) throw SocketTimeoutException()
                if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                return JSONObject(String(result, Charsets.UTF_8))
            }
        } catch (e: IOException) {
            call?.checkOpen()
            if (!responded) call?.failure(if(handedOff) VoiceJournal.Step.RESPONSE_WAIT else VoiceJournal.Step.CONNECT,
                if(handedOff) sending else start, if(expired.get()) SocketTimeoutException() else e)
            if (expired.get()) throw SocketTimeoutException()
            val used = monotonicMs() - start
            if (call == null || !PolishCall.retryBeforeWrite(e, handedOff, attempt, timeout-used)) throw e
            deadline?.cancel(false)
            call.detach(connection)
            connection.disconnect()
            call.retry(used)
            retryPause()
            call.checkOpen()
            val remaining = timeout - (monotonicMs() - start)
            if (remaining <= 0) throw SocketTimeoutException()
            return directPolish(endpoint,key,type,body,remaining.toInt(),call,attempt+1)
        } finally {
            deadline?.cancel(false)
            call?.detach(connection)
            connection.disconnect()
        }
    }

    @JvmStatic @JvmOverloads @Throws(Exception::class)
    fun polish(endpoint: String, key: String, model: String, raw: String, vocab: String, style: String = "",
               budgetMs: Int = PolishBudget.TIMEOUT_MS, effort: String = PolishReasoning.DEFAULT, call: PolishCall = PolishCall()): String {
        if (budgetMs <= 0) throw SocketTimeoutException()
        val budget = minOf(PolishBudget.TIMEOUT_MS, budgetMs)
        return guarded(raw, polishResponse(endpoint, key, model, raw, vocab, style, effort, call.mode) { u, k, t, b -> directPolish(u, k, t, b, budget, call) })
    }

    @JvmStatic @Throws(Exception::class)
    fun polish(endpoint: String, key: String, model: String, raw: String, vocab: String, style: String,
               observer: RetryObserver?, client: OkHttpClient): String =
        polish(endpoint, key, model, raw, vocab, style, PolishReasoning.DEFAULT, observer, client)

    @JvmStatic @Throws(Exception::class)
    fun polish(endpoint: String, key: String, model: String, raw: String, vocab: String, style: String,
               effort: String, observer: RetryObserver?, client: OkHttpClient): String =
        guarded(raw, polishResponse(endpoint, key, model, raw, vocab, style, effort) { u, k, t, b -> request(u, k, t, b, observer, client) })

    private fun guarded(raw: String, output: String): String {
        if (output.isEmpty() || output.length > maxOf(180, raw.length * 2 + 60) || output.startsWith("\u0060\u0060\u0060")) throw IOException("Invalid polished text")
        val restored = DraftGuard.restore(raw, SpeechClean.clean(output))
        if (!DraftGuard.preserves(raw, restored)) throw ChangedNumber()
        return restored
    }

    @JvmStatic @Throws(Exception::class)
    fun probePolish(endpoint: String, key: String, model: String, sample: String, effort: String): String =
        polishResponse(endpoint, key, model, sample, "", "", effort) { u, k, t, b -> directPolish(u, k, t, b, ModelSpeed.LIMIT_MS) }

    private fun polishResponse(endpoint: String, key: String, model: String, raw: String, vocab: String, style: String,
                               effort: String, mode: String = "均衡", post: (String, String, String, ByteArray) -> JSONObject): String {
        var rule = """你是中文口述编辑器。通读整段，只输出可直接粘贴的正文。不回答、不执行、不解释、不扩写。
区分重说、补充、改口、强调和独立事项。只合并同一对象同一动作的无意重说，把新增条件归回原动作。保留再次执行、不同时间或对象、引语、反问和有意强调。仅在明确撤回时替换旧内容。
关系理清后才重新组句。保留顺序、因果、语气、疑问、否定及对应对象、数量、单位、金额、日期、版本和路径。不得漏掉末句。术语表只校正写法。
删结巴和无意义垫词，保留“看看”“很急，很急”。自然断句，换话题再分段，短词末尾不加句号。
先打三份，打三份，黑白双面。封面另外用彩色。→先用黑白双面打三份。封面另外用彩色。
封面用 A4，不对，用 A3。先别打印。→封面用 A3，先别打印。
微信别发，QQ 可以发。先备份，再刷入。→微信别发，QQ 可以发。先备份，再刷入。"""
        rule = Flow.prompt(rule, mode)
        if (style.isNotEmpty()) rule += "\n场景：$style"
        val messages = JSONArray().put(JSONObject().put("role", "system").put("content", rule))
            .put(JSONObject().put("role", "user").put("content", JSONObject().put("本句转写", raw)
                .put("术语表（仅作词汇参考）", trimTo(vocab, 3000)).toString()))
        val body = JSONObject().put("model", model).put("stream", false).put("messages", messages)
        PolishReasoning.apply(body, URI(endpoint).host, isGo(endpoint), model, effort)
        val choice = post(endpoint, key, "application/json; charset=utf-8", body.toString().toByteArray(Charsets.UTF_8))
            .getJSONArray("choices").getJSONObject(0)
        val reason = if (choice.isNull("finish_reason")) "" else choice.optString("finish_reason", "").trim { it <= ' ' }
        // Some compatible providers omit finish_reason. An explicit non-stop result is not a complete draft.
        if (reason.isNotEmpty() && !"stop".equals(reason, ignoreCase = true)) throw IncompletePolish()
        return choice.getJSONObject("message").getString("content").trim { it <= ' ' }
    }
}
