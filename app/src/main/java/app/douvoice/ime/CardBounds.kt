package app.douvoice.ime

class CardBounds {
    companion object {
        @JvmStatic fun move(origin: Int, delta: Float, screen: Int, card: Int, margin: Int): Int {
            val max = maxOf(0, screen - card)
            val inset = minOf(maxOf(0, margin), max / 2)
            return maxOf(inset, minOf(max - inset, origin + Math.round(delta)))
        }
    }
}
