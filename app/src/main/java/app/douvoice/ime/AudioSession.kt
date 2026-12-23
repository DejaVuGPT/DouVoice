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
    @Volatile internal var linkObserver:((Exception)->Unit)?=null
    private var position = 0L
    @Volatile private var abortCapture=false
    private val preserving=AtomicBoolean()
    @Volatile private var nextReconnect=0L
    private var reconnectDelay=200L
    @Volatile private var lastPartial=""
    private val completeText = StringBuilder()
    @Volatile private var savedInterrupted=false
    private var task: Future<String>? = null
    private val activeHttp = java.util.concurrent.atomic.AtomicReference<okhttp3.Call?>()

    private fun open(): Echo {
        if (closed || abortCapture) throw InterruptedIOException()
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
            if (closed || abortCapture) return
            spool.seek(size)
            spool.write(pcm, 0, count)
            size += count
        }
        val waiting=interrupted
        if (Echo.URL == url && !abortCapture && (waiting == null || (transientFailure(waiting) && Net.monotonicMs()>=nextReconnect)) && queued.compareAndSet(false, true)) {
            try {
                sender.execute {
                    try {
                        if (closed || abortCapture) return@execute
                        val old=interrupted
                        if(old!=null) {
                            if(!transientFailure(old) || Net.monotonicMs()<nextReconnect) return@execute
                            interrupted=null
                            retryObserver?.onRetry(reconnectDelay)
                        }
                        while (size - position >= WINDOW + MIN) finishWindow(WINDOW, false)
                        val length = minOf(WINDOW.toLong(), size - position).toInt()
                        if (length > 0) (echo ?: open()).flushFrom(length, false, ::readWindow)
                    } catch (ex: Exception) {
                        linkObserver?.invoke(ex)
                        interrupted = ex
                        echo?.finalizedText?.takeIf{it.isNotBlank()}?.let{lastPartial=it}
                        nextReconnect=Net.monotonicMs()+reconnectDelay
                        reconnectDelay=minOf(4000L,reconnectDelay*2)
                        drop()
                    } finally {
                        queued.set(false)
                    }
                }
            } catch (_: RejectedExecutionException) { queued.set(false) }
        }
    }

    private fun readWindow(offset: Int, count: Int): ByteArray = synchronized(spool) {
        if (closed || abortCapture) throw InterruptedIOException()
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
        lastPartial=""
        reconnectDelay=200L
        if (out.isNotBlank()) synchronized(completeText) {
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
                linkObserver?.invoke(ex)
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
        if (closed || abortCapture) throw InterruptedIOException()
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

    fun saveInterrupted(folder:File):Boolean = synchronized(spool) {
        abortCapture=true
        if(savedInterrupted) return@synchronized true
        if(closed || size<=0 || size>0xFFFF_FFD0L || size%2!=0L) return@synchronized false
        try {
            if(!folder.exists() && !folder.mkdirs()) return@synchronized false
            val stamp=java.text.SimpleDateFormat("yyyyMMdd-HHmmss-SSS",java.util.Locale.ROOT).format(java.util.Date())
            val dest=File(folder,"$stamp-interrupted.wav")
            val temp=File.createTempFile(".interrupted-", ".tmp",folder)
            try {
                java.io.FileOutputStream(temp).use { output ->
                    val header=java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                    header.putInt(0x46464952).putInt((36+size).toInt()).putInt(0x45564157).putInt(0x20746d66).putInt(16)
                    header.putShort(1).putShort(1).putInt(16000).putInt(32000).putShort(2).putShort(16)
                    header.putInt(0x61746164).putInt(size.toInt())
                    output.write(header.array())
                    spool.seek(0);var remaining=size;val buf=ByteArray(16384)
                    while(remaining>0) {val n=minOf(remaining,buf.size.toLong()).toInt();spool.readFully(buf,0,n);output.write(buf,0,n);remaining-=n}
                    output.fd.sync()
                }
                if(dest.exists() || !temp.renameTo(dest)) throw IOException("Unable to save audio")
                savedInterrupted=true
                val partial=echo?.finalizedText.orEmpty().ifBlank {lastPartial}
                val transcript=synchronized(completeText){listOf(completeText.toString(),partial).filter{it.isNotBlank()}.joinToString("\n")}
                if(transcript.isNotBlank()) runCatching {File(folder,dest.name+".txt").writeText(transcript)}
                true
            } finally { temp.delete() }
        } catch(_:Exception){false}
    }
    fun preserveAndClose(folder:File,onSaved:(Boolean)->Unit = {}) {
        synchronized(this) {
            if(closed || !preserving.compareAndSet(false,true)) return
            abortCapture=true
        }
        Thread({
            var saved=false
            try { saved=saveInterrupted(folder) } finally {
                preserving.set(false)
                close()
                onSaved(saved)
            }
        },"interrupted-audio-save").start()
    }
    override fun close() {
        synchronized(this) {
            if (closed || preserving.get()) return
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
