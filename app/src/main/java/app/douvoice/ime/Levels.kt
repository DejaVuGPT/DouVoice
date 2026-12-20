package app.douvoice.ime

import kotlin.math.ln1p
import kotlin.math.sqrt

object Levels {
    @JvmStatic fun pcm(data: ByteArray, offset: Int, length: Int): Float {
        var sum = 0.0
        val end = offset + length
        for (i in offset until end - 1 step 2) {
            val sample = (data[i].toInt() and 255) or (data[i + 1].toInt() shl 8)
            sum += sample.toDouble() * sample
        }
        return minOf(1.0, ln1p(sqrt(sum / maxOf(1, length / 2)) / 100) / 4.6).toFloat()
    }
}
