package app.douvoice.ime

object PolishBudget {
    const val TIMEOUT_MS = 120_000
    @JvmStatic fun deadline(polishStartedAt: Long): Long = polishStartedAt + TIMEOUT_MS
    @JvmStatic fun remaining(deadline: Long, now: Long): Int =
        if (deadline == 0L) TIMEOUT_MS else (deadline - now).coerceIn(0L, TIMEOUT_MS.toLong()).toInt()
}
