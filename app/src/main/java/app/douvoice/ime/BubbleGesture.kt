package app.douvoice.ime

/** Reusable, deterministic classification of a single pointer gesture. */
class BubbleGesture {
    companion object { const val HOLD_MS = 2000L }
    enum class Outcome { NONE, TAP, RECORD }

    private var down = false
    private var blocked = false
    private var since = 0L

    fun start(start: Long) {
        since = start
        down = true
        blocked = false
    }

    fun cancel() {
        blocked = true
        down = false
    }

    fun pending() = down && !blocked
    fun deadline() = since + HOLD_MS
    fun fraction(now: Long) = if (pending()) minOf(1f, maxOf(0L, now - since) / HOLD_MS.toFloat()) else 0f
    fun timer(now: Long): Outcome {
        if (!pending() || now < deadline()) return Outcome.NONE
        cancel()
        return Outcome.RECORD
    }

    fun release(now: Long, inside: Boolean): Outcome {
        if (!pending() || !inside) {
            cancel()
            return Outcome.NONE
        }
        val result = if (now >= deadline()) Outcome.RECORD else Outcome.TAP
        cancel()
        return result
    }
}
