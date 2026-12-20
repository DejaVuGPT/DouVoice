package app.douvoice.ime

/** Main-thread clock. A focus notification may wake an attempt early, but cannot
 * extend its timer or claim a callback twice. */
class EditorWait {
    private var ticket = 0L
    private var armed = false
    private var deadline = -1L
    private var nextWake = 0L
    fun clear() {
        armed = false
        deadline = -1L
        nextWake = 0L
    }
    fun arm(now: Long, delay: Long): Long {
        if (deadline < 0) deadline = now + delay
        armed = true
        return ++ticket
    }
    fun remaining(now: Long) = maxOf(0L, deadline - now)
    fun wake(now: Long): Boolean {
        if (!armed || now < nextWake || now >= deadline) return false
        nextWake = now + 32
        return true
    }
    fun claim(id: Long, now: Long): Int {
        if (!armed || id != ticket) return -1
        armed = false
        if (now < deadline) return 0
        deadline = -1L
        return 1
    }
}
