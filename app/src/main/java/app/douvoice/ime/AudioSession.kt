package app.douvoice.ime

import java.io.File
import java.io.RandomAccessFile
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ProtocolException
import java.net.SocketTimeoutException
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicBoolean
import java.util.function.Consumer
import javax.net.ssl.SSLException

/** Single PCM writer. Only the sender touches the streaming protocol. */
class AudioSession @JvmOverloads constructor(
    @JvmField val url: String, @JvmField val key: String, @JvmField val model: String,
    words: String, @JvmField val preview: Consumer<String>?, fake: Factory?, cacheDir: File? = null
) : AutoCloseable {
    fun interface Factory { fun open(): Echo }

    @JvmField val factory: Factory = fake ?: Factory { Echo(key, model, words) }
    private val file = File.createTempFile("dv-asr-", ".pcm", cacheDir)
    private val spool = try { RandomAccessFile(file, "rw") }
        catch (ex: Exception) { file.delete(); throw ex }
    // Open descriptors stay usable after unlink on Android. A crash leaves no named audio file.
    init { file.delete() }
    private val sender = Executors.newSingleThreadExecutor()
    private val queued = AtomicBoolean()
    @JvmField @Volatile var size = 0L
    @JvmField @Volatile var echo: Echo? = null
    @JvmField @Volatile var closed = false
    @JvmField @Volatile var interrupted: Exception? = null
    @JvmField @Volatile var retryObserver: Net.RetryObserver? = null
    private var position = 0L
    private val completeText = StringBuilder()
    private var task: Future<String>? = null
    private val activeHttp = java.util.concurrent.atomic.AtomicReference<okhttp3.Call?>()

    private fun open(): Echo {
        if (closed) throw InterruptedIOException()
        val stream = factory.open()
        echo = stream
        if (closed) {
            stream.close()
            throw InterruptedIOException()
        }
        stream.preview = preview
        return stream
    }
    fun append(pcm: ByteArray, count: Int) {
        synchronized(spool) {
            if (closed) return
            spool.seek(size)
            spool.write(pcm, 0, count)
            size += count
        }
        if (Echo.URL == url && interrupted == null && queued.compareAndSet(false, true)) {
            try {
                sender.execute {
                    try {
                        if (closed || interrupted != null) return@execute
                        while (size - position >= WINDOW + MIN) finishWindow(WINDOW, false)
                        val length = minOf(WINDOW.toLong(), size - position).toInt()
                        if (length > 0) (echo ?: open()).flushFrom(length, false, ::readWindow)
                    } catch (ex: Exception) {
                        interrupted = ex
                        drop()
                    } finally {
                        queued.set(false)
                    }
                }
            } catch (_: RejectedExecutionException) { queued.set(false) }
        }
    }

    private fun readWindow(offset: Int, count: Int): ByteArray = synchronized(spool) {
        if (closed) throw InterruptedIOException()
        ByteArray(count).also {
            spool.seek(position + offset)
            spool.readFully(it)
        }
    }

    fun offline(): Boolean = interrupted != null || echo?.failure != null
    fun drop() {
        val stream = echo
        echo = null
        stream?.close()
    }

    private fun finishWindow(length: Int, manual: Boolean) {
        if (closed) throw InterruptedIOException()
        val out = if (Echo.URL != url) {
            Net.transcribe(url, key, model, readWindow(0, length), retryObserver, Net.LONG_ASR) { http ->
                activeHttp.set(http)
                if (closed && http != null) http.cancel()
            }
        } else finishRealtime(length, manual)
        // Advance only after a successful window. A retry never reuses a partial transcript.
        position += length
        if (out.isNotBlank()) {
            if (completeText.isNotEmpty()) completeText.append('\n')
            completeText.append(out)
        }
    }

    private fun finishRealtime(length: Int, manual: Boolean): String {
        var retryAt = 0L
        var attempt = 0
        while (true) {
            try {
                interrupted?.let { throw it }
                return (echo ?: open()).finishFrom(length, ::readWindow)
            } catch (ex: Exception) {
                if (closed || manual || attempt >= 1 || Thread.currentThread().isInterrupted || !transientFailure(ex)) throw ex
                retryAt = Net.monotonicMs()
                Net.retryPause()
            } finally {
                drop()
                interrupted = null
                if (attempt == 1) retryObserver?.onRetry(maxOf(0, Net.monotonicMs() - retryAt))
            }
            attempt++
        }
    }

    private fun complete(manual: Boolean): String {
        if (closed) throw InterruptedIOException()
        if (size <= 0 || size % 2L != 0L) throw IOException("Invalid recording")
        while (size - position >= WINDOW + MIN) finishWindow(WINDOW, manual)
        val remaining = size - position
        if (remaining > 0) finishWindow(remaining.toInt(), manual)
        return completeText.toString()
    }

    @JvmOverloads @Throws(Exception::class)
    fun result(manual: Boolean = false): String {
        val waiting = synchronized(this) {
            if (closed) throw InterruptedIOException()
            sender.submit(Callable { complete(manual) }).also { task = it }
        }
        return try {
            waiting.get()
        } catch (ex: InterruptedException) {
            waiting.cancel(true)
            drop()
            Thread.currentThread().interrupt()
            throw InterruptedIOException()
        } catch (_: CancellationException) {
            throw InterruptedIOException()
        } catch (ex: ExecutionException) {
            throw (ex.cause as? Exception ?: ex)
        } finally {
            synchronized(this) { if (task === waiting) task = null }
        }
    }

    override fun close() {
        synchronized(this) {
            if (closed) return
            closed = true
            task?.cancel(true)
            sender.shutdownNow()
        }
        activeHttp.getAndSet(null)?.cancel()
        drop()
        synchronized(spool) {
            try { spool.close() } finally { file.delete() }
        }
    }
    companion object {
        const val WINDOW = 960000 // 30 seconds of 16 kHz mono PCM16 per request
        const val MIN = 3200
        @JvmStatic fun transientFailure(ex: Exception): Boolean {
            if (ex is Net.HttpError) return Net.retryable(ex)
            return ex is IOException && !(ex is InterruptedIOException && ex !is SocketTimeoutException) &&
                ex !is SSLException && ex !is Echo.Rejected && ex !is ProtocolException
        }
    }
}
