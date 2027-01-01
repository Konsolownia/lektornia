package pl.lektornia.app.core

/** [covered] is how many chars of the query the line accounts for. */
data class Match(val line: Int, val score: Double, val covered: Int)

/**
 * All subtitle lines of the voice pack in flat arrays. GTA VI has about 396 000 lines, so
 * one object per line would not be affordable on a phone.
 */
class LineIndex(
    private val folded: ByteArray,
    private val foldedStart: IntArray,
    private val original: ByteArray,
    private val originalStart: IntArray,
    /** Position of the clip's local header in the zip, or -1 when the pack has no clip for the line. */
    private val clipHeader: LongArray,
    private val clipSize: IntArray,
) {
    val size: Int get() = clipHeader.size

    fun text(line: Int) = String(original, originalStart[line], originalStart[line + 1] - originalStart[line], Charsets.UTF_8)
    fun foldedText(line: Int): ByteArray = folded.copyOfRange(foldedStart[line], foldedStart[line + 1])
    fun hasClip(line: Int) = clipHeader[line] >= 0
    fun clipHeaderOffset(line: Int) = clipHeader[line]
    fun clipSize(line: Int) = clipSize[line]

    /** The pack stores about half of its lines without their last few chars, e.g. "za chwi" for "za chwilę.". */
    private fun isCutOff(from: Int, to: Int) =
        to - from >= MIN_CUT_LENGTH && folded[to - 1].toInt().toChar() !in END_MARKS

    /** Best line for [query], or null when nothing is similar enough to be trusted. */
    fun find(query: ByteArray): Match? {
        if (query.size < MIN_LENGTH) return null
        val sim = Similarity(query)
        var best = threshold(query.size)
        var bestLine = -1
        var covered = query.size
        for (line in 0 until size) {
            val from = foldedStart[line]
            val to = foldedStart[line + 1]
            val n = to - from
            val mayBeStart = n < query.size && query.size <= n * MAX_GROWTH && isCutOff(from, to)
            if (!mayBeStart && sim.upperBound(n) < best) continue
            val whole = sim.ratio(folded, from, to)
            var score = whole
            var used = query.size
            if (mayBeStart) {
                val start = sim.startRatio(n)
                // The small share of the whole score makes complete and longer lines win over shorter ones.
                val mixed = 0.97 * start + 0.03 * whole
                if (start >= START_THRESHOLD && mixed > whole) {
                    score = mixed
                    used = n
                }
            }
            // On a tie keep the first line, unless only the later one has a recording.
            if (score > best || (score == best && (bestLine < 0 || (!hasClip(bestLine) && hasClip(line))))) {
                best = score
                bestLine = line
                covered = used
                if (score == 100.0 && hasClip(line)) break
            }
        }
        return if (bestLine < 0) null else Match(bestLine, best, covered)
    }

    companion object {
        const val MIN_LENGTH = 3

        /** Shorter lines are stored complete, and too many others start the same way. */
        private const val MIN_CUT_LENGTH = 20
        /** Clip lengths show that hardly any line lost more than a third of its text. */
        private const val MAX_GROWTH = 1.5
        private const val START_THRESHOLD = 90.0
        private const val END_MARKS = ".!?\"')-*~:;,"

        /**
         * Measured on the real GTA VI list: correctly read lines score 88+ even with 8% wrong
         * characters, while short lines have look-alikes in the 80s. So short text must match better.
         */
        fun threshold(length: Int): Double = when {
            length < 15 -> 87.0
            length < 30 -> 84.0
            length < 60 -> 78.0
            else -> 72.0
        }
    }
}
