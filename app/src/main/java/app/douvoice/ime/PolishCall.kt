package app.douvoice.ime

import java.io.*
import java.net.*
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicBoolean

/** One dictation owns its connection. Never replay a POST after body handoff. */
class PolishCall(private val timing: RunTiming? = null) {
    var mode = "均衡"
    private val active = AtomicReference<HttpURLConnection?>()
    private val closed = AtomicBoolean()
    fun checkOpen() {
        if (closed.get() || Thread.currentThread().isInterrupted) throw InterruptedIOException()
    }
    fun attach(c: HttpURLConnection) {
        active.set(c)
        checkOpen()
    }
    fun detach(c: HttpURLConnection) { active.compareAndSet(c,null) }
    fun cancel() {
        closed.set(true)
        val c = active.getAndSet(null) ?: return
        // Android's disconnect can block. Never wait on the UI thread.
        disconnects.execute { runCatching { c.disconnect() } }
    }
    fun stage(step: VoiceJournal.Step, start: Long) {
        timing?.stage(step, VoiceJournal.Reason.COMPLETED, 0, start)
    }
    fun failure(step:VoiceJournal.Step, start:Long, error:IOException) {
        timing?.stage(step,VoiceJournal.from(error),VoiceJournal.code(error),start)
    }
    fun retry(ms:Long) { timing?.retry(false,ms) }
    companion object {
        private val disconnects = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
            Thread(r,"polish-close").apply { isDaemon=true }
        }
        @JvmStatic fun retryBeforeWrite(e:IOException, handedOff:Boolean, attempt:Int, left:Long):Boolean =
            !handedOff && attempt==0 && left>=1500 && (e is UnknownHostException ||
                e is SocketException || e is SocketTimeoutException || e is EOFException)
    }
}
