package app.douvoice.ime

import android.content.Context
import android.os.SystemClock
import app.douvoice.ime.VoiceJournal.Step.*
import app.douvoice.ime.VoiceJournal.Reason.*
import java.util.concurrent.atomic.AtomicBoolean

/** One dictation, from opening the entry point to fill confirmation or termination. */
class RunTiming(c: Context, @JvmField val id: Long, @JvmField val bubble: Boolean, @JvmField val start: Long) {
    internal var memo=false
    var translatedFrom:String? = null
    internal var draft:VoiceBook.Draft?=null
    @JvmField val context: Context = c.applicationContext
    @JvmField val ended = AtomicBoolean()
    @Volatile @JvmField var asr = -1L
    @JvmField var polish = -1L
    @JvmField var insert = -1L

    @Synchronized fun startAsr() {
        if (asr < 0) asr = now()
    }

    @Synchronized fun asr(reason: VoiceJournal.Reason, code: Int) {
        val at = asr
        asr = -1
        stage(TRANSCRIBE, reason, code, at)
    }

    fun retry(transcription: Boolean, elapsed: Long) {
        if (!ended.get()) VoiceJournal.add(context, id, bubble, RETRY, if (transcription) RETRY_ASR else RETRY_POLISH, 0, elapsed,memo)
    }

    fun stage(step: VoiceJournal.Step, reason: VoiceJournal.Reason, code: Int, at: Long) {
        if (!ended.get()) VoiceJournal.add(context, id, bubble, step, reason, code, if (at < 0) -1 else maxOf(0, now() - at),memo)
    }

    fun finish(reason: VoiceJournal.Reason) {
        if (ended.compareAndSet(false, true)) VoiceJournal.add(context, id, bubble, TOTAL, reason, 0, maxOf(0, now() - start),memo)
    }

    companion object {
        @JvmStatic fun now(): Long = SystemClock.elapsedRealtime()
    }
}
