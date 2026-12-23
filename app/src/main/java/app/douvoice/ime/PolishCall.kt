package app.douvoice.ime

import java.io.*
import java.net.*
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicBoolean

/** One dictation owns its connection. Never replay a POST after body handoff. */
class PolishCall(private val timing: RunTiming? = null) {
    private val active = AtomicReference<HttpURLConnection?>()
    private val closed = AtomicBoolean()
    private val children = java.util.concurrent.ConcurrentHashMap.newKeySet<PolishCall>()
    fun child(): PolishCall {
        checkOpen()
        val child = PolishCall(timing)
        children.add(child)
        try { checkOpen() } catch (e: IOException) { children.remove(child); child.cancel(); throw e }
        return child
    }
    fun remove(child: PolishCall) { children.remove(child); child.cancel() }
    fun cancelChildren() { for (child in children) remove(child) }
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
        cancelChildren()
        val c = active.getAndSet(null) ?: return
        // Android's disconnect can block. Never wait on the UI thread.
        disconnects.execute { runCatching { c.disconnect() } }
    }
    /** Stage clock: the same base RunTiming.stage measures against (elapsedRealtime). */
    fun stageClock(): Long = if (timing != null) RunTiming.now() else -1L
    fun stage(step: VoiceJournal.Step, start: Long) {
        timing?.stage(step, VoiceJournal.Reason.COMPLETED, 0, start)
    }
    fun failure(step:VoiceJournal.Step, start:Long, error:IOException) {
        timing?.stage(step,VoiceJournal.from(error),VoiceJournal.code(error),start)
    }
    fun retry(ms:Long) { timing?.retry(false,ms) }
    fun retryCause(e:Exception) {timing?.stage(VoiceJournal.Step.POLISH_LINK,VoiceJournal.from(e),VoiceJournal.code(e),-1)}
    fun plan(chunks:Int,effort:String) {
        val reason=when(effort) {
            "none","disabled"->VoiceJournal.Reason.REASONING_NONE
            "low"->VoiceJournal.Reason.REASONING_LOW
            "medium"->VoiceJournal.Reason.REASONING_MEDIUM
            "high"->VoiceJournal.Reason.REASONING_HIGH
            "max"->VoiceJournal.Reason.REASONING_MAX
            "xhigh"->VoiceJournal.Reason.REASONING_XHIGH
            "enabled"->VoiceJournal.Reason.REASONING_ENABLED
            else->VoiceJournal.Reason.REASONING_DEFAULT
        }
        timing?.stage(VoiceJournal.Step.POLISH_PLAN,reason,0,-1)
        timing?.stage(VoiceJournal.Step.POLISH_PLAN,VoiceJournal.Reason.CHUNK_COUNT,chunks.coerceAtMost(15),-1)
    }
    companion object {
        private val disconnects = java.util.concurrent.Executors.newCachedThreadPool { r ->
            Thread(r,"polish-close").apply { isDaemon=true }
        }
        @JvmStatic fun retryBeforeWrite(e:IOException, handedOff:Boolean, attempt:Int, left:Long):Boolean =
            !handedOff && attempt==0 && left>=1500 && (e is UnknownHostException ||
                e is SocketException || e is SocketTimeoutException || e is EOFException)
    }
}
