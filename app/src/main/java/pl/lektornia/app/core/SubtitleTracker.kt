package pl.lektornia.app.core

/**
 * Turns the text lines seen in each captured frame into "speak this now" events.
 *
 * Lines are followed by what they say, not by where they are: a subtitle that moves up when the
 * next one appears is still the same subtitle and is spoken only once.
 */
class SubtitleTracker(private val index: LineIndex, private val forgetFrames: Int = 5) {
    private class Active(val line: Int, val text: ByteArray, var missing: Int = 0)
    private class Found(val match: Match, val text: ByteArray)

    private val active = ArrayList<Active>()
    private var pending = emptySet<Int>()
    private val cache = object : LinkedHashMap<String, Found?>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Found?>) = size > 96
    }

    fun reset() {
        active.clear()
        pending = emptySet()
    }

    /** [lines] are the visible text lines from top to bottom. Call it for every frame, also for empty ones. */
    fun onFrame(lines: List<String>): List<Match> {
        val visible = lines.map { it.trim() }.filter(::looksLikeText).takeLast(MAX_LINES)
        val found = segment(visible)
        val seen = visible.map(TextFold::bytes)

        for (a in active) {
            val present = found.any { it.match.line == a.line } || seen.any { it.size >= 3 && belongsTo(it, a.text) }
            a.missing = if (present) 0 else a.missing + 1
        }
        active.removeAll { it.missing > forgetFrames }

        val speak = ArrayList<Match>()
        val nowPending = HashSet<Int>()
        for (f in found) {
            if (active.any { it.line == f.match.line || belongsTo(f.text, it.text) }) continue
            // A near-perfect read is trusted at once. Anything else has to look the same twice.
            if (f.match.score >= CERTAIN || f.match.line in pending) {
                // The screen may show more than the pack stores; the rest belongs to this subtitle too.
                val stored = index.foldedText(f.match.line)
                active += Active(f.match.line, if (f.match.covered < f.text.size) f.text else stored)
                speak += f.match
            } else {
                nowPending += f.match.line
            }
        }
        pending = nowPending
        return speak
    }

    /** Splits the visible lines into subtitles; one subtitle may be wrapped over several lines. */
    private fun segment(lines: List<String>): List<Found> {
        val n = lines.size
        val score = DoubleArray(n + 1)
        val from = IntArray(n + 1)
        val pick = arrayOfNulls<Found>(n + 1)
        for (end in 1..n) {
            score[end] = score[end - 1]
            from[end] = end - 1
            for (start in 0 until end) {
                val f = lookup(lines.subList(start, end).joinToString(" ")) ?: continue
                val s = score[start] + f.match.covered * f.match.score
                if (s > score[end]) {
                    score[end] = s
                    from[end] = start
                    pick[end] = f
                }
            }
        }
        val out = ArrayList<Found>()
        var i = n
        while (i > 0) {
            pick[i]?.let(out::add)
            i = from[i]
        }
        return out.asReversed()
    }

    private fun lookup(text: String): Found? = cache.getOrPut2(text) {
        val whole = TextFold.bytes(text)
        val candidates = mutableListOf(whole)
        SPEAKER.find(text)?.let { candidates += TextFold.bytes(text.substring(it.range.last + 1)) }
        candidates.mapNotNull { q -> index.find(q)?.let { Found(it, q) } }.maxByOrNull { it.match.score }
    }

    private inline fun <K, V> LinkedHashMap<K, V>.getOrPut2(key: K, make: () -> V): V {
        if (containsKey(key)) @Suppress("UNCHECKED_CAST") return get(key) as V
        return make().also { put(key, it) }
    }

    private fun belongsTo(part: ByteArray, whole: ByteArray): Boolean =
        part.size <= whole.size + 4 && Similarity.partial(part, whole) >= SAME

    companion object {
        private const val MAX_LINES = 5
        private const val CERTAIN = 95.0
        private const val SAME = 88.0
        private val SPEAKER = Regex("""^[^:]{1,30}:\s+(?=\S)""")

        fun looksLikeText(s: String): Boolean {
            if (s.length < LineIndex.MIN_LENGTH) return false
            val odd = s.count { !it.isLetter() && it !in " .,!?-–—'\":„”’…" }
            return odd <= s.length * 0.3
        }
    }
}
