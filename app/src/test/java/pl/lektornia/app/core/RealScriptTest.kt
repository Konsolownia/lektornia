package pl.lektornia.app.core

import com.google.gson.JsonParser
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/** Matching quality on the real GTA VI script when GTA6_SCRIPT points to its subtitles.json; skipped otherwise. */
class RealScriptTest {
    private val rnd = Random(7)

    private fun index(lines: List<String>): LineIndex {
        val f = lines.map(TextFold::bytes)
        val starts = f.runningFold(0) { a, b -> a + b.size }.toIntArray()
        val all = ByteArray(starts.last())
        f.forEachIndexed { i, b -> b.copyInto(all, starts[i]) }
        return LineIndex(all, starts, all, starts, LongArray(lines.size) { it.toLong() }, IntArray(lines.size) { 1 })
    }

    private fun misread(b: ByteArray) =
        b.map { if (rnd.nextInt(100) < 3) "abcdeiklmnorstz"[rnd.nextInt(15)].code.toByte() else it }.toByteArray()

    private fun near(a: ByteArray, b: ByteArray): Boolean {
        val n = minOf(a.size, b.size)
        return a.copyOf(n).contentEquals(b.copyOf(n)) || Similarity(a).ratio(b) >= 85
    }

    @Test fun realScript() {
        val path = System.getenv("GTA6_SCRIPT")
        assumeTrue(path != null && File(path).exists())
        val lines = File(path).reader().use { r ->
            JsonParser.parseReader(r).asJsonObject["entries"].asJsonArray.map { it.asJsonObject["text"].asString }
        }
        val index = index(lines)
        val cut = lines.indices.filter { index.foldedText(it).size >= 20 && lines[it].trimEnd().last().isLetter() }
        println("${lines.size} lines, ${cut.size} cut off")

        for (percent in listOf(10, 20, 40)) {
            var right = 0; var wrong = 0; var certain = 0
            val sample = List(300) { cut[rnd.nextInt(cut.size)] }
            for (i in sample) {
                val text = index.foldedText(i)
                val tail = index.foldedText(cut[rnd.nextInt(cut.size)])
                val lost = (1 + rnd.nextInt(1 + text.size * 2 * percent / 100)).coerceAtMost(tail.size)
                val m = index.find(misread(text + tail.copyOf(lost))) ?: continue
                if (near(index.foldedText(m.line), text)) { right++; if (m.score >= 95) certain++ } else wrong++
            }
            println("about $percent% missing: right $right of 300, certain at once $certain, wrong $wrong")
            if (percent == 10) assertTrue(right >= 297 && certain >= 200 && wrong <= 1)
        }

        // Every tenth line is taken out and asked for: anything found is a wrong clip.
        val kept = index(lines.filterIndexed { i, _ -> i % 10 != 0 })
        var asked = 0; var played = 0; var certain = 0; var byStart = 0
        while (asked < 300) {
            val q = index.foldedText(rnd.nextInt(lines.size / 10) * 10)
            if (q.size < 12) continue
            asked++
            val m = kept.find(misread(q)) ?: continue
            if (near(kept.foldedText(m.line), q)) continue
            played++; if (m.score >= 95) certain++
            if (m.covered < q.size) { byStart++; println("  by start: ${String(q)} -> ${kept.text(m.line)}") }
        }
        println("text not in the script: $played of $asked play something else, $certain at once, $byStart because of the start check")
        assertTrue(byStart <= 3)

        // The same lines with an end mark take the path without the start check.
        val plain = index(lines.map { "$it." })
        val queries = List(150) { misread(index.foldedText(rnd.nextInt(lines.size))) }
        fun ms(i: LineIndex): Double { val t = System.nanoTime(); queries.forEach(i::find); return (System.nanoTime() - t) / 1e6 / queries.size }
        ms(plain); ms(index)
        println("per lookup: %.1f ms without, %.1f ms with the start check".format(ms(plain), ms(index)))
    }
}
