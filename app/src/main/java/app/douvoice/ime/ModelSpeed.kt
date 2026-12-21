package app.douvoice.ime

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import org.json.JSONException

/** Uses a fixed, synthetic test utterance. Never uses the microphone, vocabulary or a draft. */
object ModelSpeed {
    const val POLISH_SAMPLE = "那个我我想测试一下中文润色，先说周二，不对，是周三，请先别发送。"
    const val MIN_PCM = 3200
    const val MAX_PCM = 160000
    const val LIMIT_MS = 12000
    fun interface Probe { @Throws(Exception::class) fun run(): String? }
    class Empty : IOException() {
        private companion object { private const val serialVersionUID = 1L }
    }

    @JvmStatic fun validKey(key: String?): Boolean = key != null && key.matches(Regex("[!-~]+"))
    @JvmStatic fun validModel(model: String?): Boolean =
        model != null && model.trim { it <= ' ' }.isNotEmpty() && model.length <= 160 && !model.matches(Regex("(?s).*\\p{Cntrl}.*"))
    @JvmStatic fun validAsr(url: String?, key: String?, model: String?): Boolean =
        key != null && model != null && validKey(key) && validModel(model) && Echo.valid(url, model, key)
    @JvmStatic fun validPolish(url: String?, key: String?, model: String?): Boolean =
        validKey(key) && validModel(model) && Net.valid(url)

    @JvmStatic @Throws(IOException::class)
    fun readSample(input: InputStream): ByteArray = input.use { source ->
        ByteArrayOutputStream().use { data ->
            val buffer = ByteArray(4096)
            while (true) {
                val read = source.read(buffer)
                if (read == -1) break
                if (data.size() + read > MAX_PCM) throw IOException("Invalid test audio")
                data.write(buffer, 0, read)
            }
            val pcm = data.toByteArray()
            if (pcm.size < MIN_PCM || pcm.size % 2 != 0) throw IOException("Invalid test audio")
            pcm
        }
    }

    @JvmStatic @Throws(Exception::class)
    fun run(probe: Probe): Long {
        val begin = System.nanoTime()
        val output = probe.run()
        val elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - begin)
        if (output == null || output.trim { it <= ' ' }.isEmpty()) throw Empty()
        return elapsed
    }

    @JvmStatic @Throws(Exception::class)
    fun asr(url: String, key: String, model: String, pcm: ByteArray): Long =
        if (Echo.URL == url) run { Echo(key, model, "").use { connection -> connection.finish(pcm, pcm.size) } }
        else run { Net.transcribe(url, key, model, pcm) }

    @JvmStatic @JvmOverloads @Throws(Exception::class)
    fun polish(url: String, key: String, model: String, effort: String = PolishReasoning.DEFAULT): Long =
        run { Net.probePolish(url, key, model, POLISH_SAMPLE, effort) }

    @JvmStatic fun failure(e: Exception, audio: Boolean): String = when (e) {
        is Empty -> "服务未返回有效文字"
        is EchoPolishError, is Net.IncompletePolish -> e.message ?: "模型结果无效"
        is Net.HttpError -> when (e.code) {
            400 -> "接口拒绝这个模型或请求参数（HTTP 400）"
            401, 403 -> "Key 或权限有误（HTTP "+e.code+"）"
            404 -> "接口或模型不存在（HTTP 404）"
            429 -> "限流或额度不足（HTTP 429）"
            else -> "请求失败（HTTP "+e.code+"）"
        }
        is InterruptedIOException -> "等待模型响应超时"
        is UnknownHostException -> "无法解析接口域名"
        is ConnectException -> "无法连接润色或转写接口"
        is SocketException -> "与接口的连接中断"
        is Echo.Rejected -> "实时转写服务拒绝请求，请检查模型、权限和额度"
        is SSLException -> "安全连接失败，请检查网络和接口证书"
        is JSONException -> if (audio) "转写接口未按约定返回文字" else "润色接口未按约定返回文字"
        else -> "无法完成请求，请检查网络和接口配置"
    }
}
