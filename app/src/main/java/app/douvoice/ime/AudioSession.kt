package app.douvoice.ime

import android.content.SharedPreferences
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ProtocolException
import java.net.SocketTimeoutException
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicBoolean
import java.util.function.Consumer
import javax.net.ssl.SSLException

/** Single PCM writer. Only the sender touches the streaming protocol. */
class AudioSession(
    @JvmField val url: String, @JvmField val key: String, @JvmField val model: String,
    words: String, @JvmField val preview: Consumer<String>?, fake: Factory?
) : AutoCloseable {
    fun interface Factory { fun open(): Echo }

    @JvmField val factory: Factory = fake ?: Factory { Echo(key, model, words) }
    @JvmField val pcm = ByteArray(1920000)
    @JvmField val sender: ExecutorService = Executors.newSingleThreadExecutor()
    @JvmField val queued = AtomicBoolean()
    @JvmField @Volatile var size = 0
    @JvmField @Volatile var echo: Echo? = null
    @JvmField @Volatile var closed = false
    @JvmField @Volatile var interrupted: Exception? = null
    @JvmField @Volatile var retryObserver: Net.RetryObserver? = null

    @JvmOverloads constructor(p: SharedPreferences, preview: Consumer<String>? = null) :
        this(p.getString("asr", Setup.WH) ?: Setup.WH, p.getString("ak", "") ?: "",
            p.getString("am", "whisper-1") ?: "whisper-1", p.getString("vocab", "") ?: "", preview, null)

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
    fun append(count: Int) {
        if (closed) return
        size += count
        if (Echo.URL == url && interrupted == null && queued.compareAndSet(false, true)) {
            try {
                sender.execute {
                    try {
                        if (closed || interrupted != null) return@execute
                        (echo ?: open()).flush(pcm, size, false)
                    } catch (ex: Exception) {
                        interrupted = ex
                        drop()
                    } finally {
                        queued.set(false)
                    }
                }
            } catch (ignored: RejectedExecutionException) {
                queued.set(false)
            }
        }
    }
    fun offline(): Boolean = interrupted != null || echo?.failure != null
    fun drop() {
        val stream = echo
        echo = null
        stream?.close()
    }
    private fun complete(manual: Boolean): String {
        if (closed) throw InterruptedIOException()
        if (Echo.URL != url) return Net.transcribe(url, key, model, pcm.copyOf(size), retryObserver)
        var retryAt = 0L
        var attempt = 0
        while (true) {
            try {
                interrupted?.let { throw it }
                return (echo ?: open()).finish(pcm, size)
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
    @JvmOverloads @Throws(Exception::class)
    fun result(manual: Boolean = false): String {
        val task = sender.submit(Callable { complete(manual) })
        try {
            return task.get(30, TimeUnit.SECONDS)
        } catch (timeout: TimeoutException) {
            task.cancel(true)
            drop()
            throw SocketTimeoutException()
        } catch (ex: ExecutionException) {
            throw (ex.cause as? Exception ?: ex)
        }
    }
    override fun close() {
        closed = true
        sender.shutdownNow()
        drop()
        pcm.fill(0)
    }
    companion object {
        @JvmStatic fun transientFailure(ex: Exception): Boolean {
            if (ex is Net.HttpError) return Net.retryable(ex)
            return ex is IOException && !(ex is InterruptedIOException && ex !is SocketTimeoutException) &&
                ex !is SSLException && ex !is Echo.Rejected && ex !is ProtocolException
        }
    }
}
