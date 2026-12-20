package app.douvoice.ime

class ScreenTap {
    companion object {
        const val GAP = 300L
        @JvmStatic fun quick(down: Long, up: Long) = up >= down && up - down <= GAP
    }

    private var firstUp = 0L
    private var window = -1

    fun start(up: Long, id: Int) {
        firstUp = up
        window = id
    }

    fun cancel() { window = -1 }

    fun takeSecond(down: Long, current: Int): Boolean {
        val match = window >= 0 && window == current && down >= firstUp && down - firstUp < GAP
        cancel()
        return match
    }

    fun takeSingle(): Int {
        val id = window
        cancel()
        return id
    }
}
