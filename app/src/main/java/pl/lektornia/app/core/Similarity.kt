package pl.lektornia.app.core

/**
 * Indel similarity, 0..100: the same measure as rapidfuzz `fuzz.ratio`, which GameReader uses.
 * The query is compiled once into bit masks, then compared with many lines cheaply.
 */
class Similarity(private val query: ByteArray) {
    val length = query.size
    private val words = (query.size + 63) / 64
    private val masks = LongArray(128 * maxOf(words, 1))
    private val state = LongArray(maxOf(words, 1))

    init {
        for (i in query.indices) {
            val c = query[i].toInt()
            if (c != TextFold.UNKNOWN.code) masks[c * words + (i ushr 6)] =
                masks[c * words + (i ushr 6)] or (1L shl (i and 63))
        }
    }

    /** Highest score a line of [n] chars could possibly reach. */
    fun upperBound(n: Int): Double =
        if (length + n == 0) 100.0 else 200.0 * minOf(length, n) / (length + n)

    fun ratio(text: ByteArray, from: Int = 0, to: Int = text.size): Double {
        val n = to - from
        if (length + n == 0) return 100.0
        if (length == 0 || n == 0) return 0.0
        return 200.0 * (if (words == 1) lcsShort(text, from, to) else lcsLong(text, from, to)) / (length + n)
    }

    /**
     * Score of the first [n] chars of the query against the whole text of the last [ratio] call.
     * The bits of that comparison already hold the answer for every shorter query.
     */
    fun startRatio(n: Int): Double {
        require(n in 1..length)
        var common = 0
        for (w in 0..(n - 1) / 64) {
            val left = n - w * 64
            val zeros = state[w].inv()
            common += java.lang.Long.bitCount(if (left >= 64) zeros else zeros and ((1L shl left) - 1))
        }
        return 100.0 * common / n
    }

    private fun lcsShort(text: ByteArray, from: Int, to: Int): Int {
        var s = -1L
        for (i in from until to) {
            val u = s and masks[text[i].toInt()]
            s = (s + u) or (s - u)
        }
        state[0] = s
        return java.lang.Long.bitCount(s.inv() and lastWordMask())
    }

    private fun lcsLong(text: ByteArray, from: Int, to: Int): Int {
        state.fill(-1L)
        for (i in from until to) {
            val row = text[i].toInt() * words
            var carry = 0L
            for (w in 0 until words) {
                val s = state[w]
                val u = s and masks[row + w]
                val partial = s + u
                val sum = partial + carry
                // Unsigned overflow of s + u + carry.
                carry = if (partial.toULong() < s.toULong() || sum.toULong() < partial.toULong()) 1L else 0L
                state[w] = sum or (s - u)
            }
        }
        var bits = 0
        for (w in 0 until words) {
            val zeros = state[w].inv()
            bits += java.lang.Long.bitCount(if (w == words - 1) zeros and lastWordMask() else zeros)
        }
        return bits
    }

    private fun lastWordMask(): Long = (length and 63).let { if (it == 0) -1L else (1L shl it) - 1 }

    companion object {
        fun ratio(a: String, b: String): Double =
            Similarity(TextFold.bytes(a)).ratio(TextFold.bytes(b))

        /** Best score of [part] against any stretch of [whole] with the same length. */
        fun partial(part: ByteArray, whole: ByteArray): Double {
            val sim = Similarity(part)
            if (part.size >= whole.size) return sim.ratio(whole)
            var best = 0.0
            for (start in 0..whole.size - part.size) {
                best = maxOf(best, sim.ratio(whole, start, start + part.size))
            }
            return best
        }
    }
}
