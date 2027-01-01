package pl.lektornia.app.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CoreTest {
    private fun index(vararg lines: String): LineIndex {
        val f = lines.map(TextFold::bytes); val o = lines.map { it.toByteArray() }
        fun starts(l: List<ByteArray>) = l.runningFold(0) { a, b -> a + b.size }.toIntArray()
        fun join(l: List<ByteArray>) = l.fold(ByteArray(0)) { a, b -> a + b }
        return LineIndex(join(f), starts(f), join(o), starts(o), LongArray(lines.size) { it.toLong() }, IntArray(lines.size) { 1 })
    }
    private fun SubtitleTracker.say(vararg lines: String) = onFrame(lines.toList()).map { it.line }

    @Test fun ratioMatchesRapidfuzz() {
        val rows = javaClass.getResource("/rapidfuzz_golden.tsv")!!.readText().lines().filter { it.isNotEmpty() }
        assertEquals(400, rows.size)
        for (row in rows) {
            val (a, b, want) = row.split('\t')
            assertEquals(row, want.toDouble(), Similarity(a.toByteArray()).ratio(b.toByteArray()), 1e-6)
        }
    }

    @Test fun foldingIgnoresPolishMarksAndQuotes() {
        assertEquals("zazolc gesla jazn", TextFold.fold("  ZAŻÓŁĆ\ngęślą  jaźń "))
        assertEquals("\"tak\" - no... e", TextFold.fold("\ufeff„Tak” – no… É"))
    }

    @Test fun unrelatedTextIsRejected() {
        val i = index("Policja! Bez nagłych ruchów!", "Serio?")
        assertEquals(0, i.find(TextFold.bytes("Policja! Bez naglych ruchow"))!!.line)
        assertNull(i.find(TextFold.bytes("Naciśnij krzyżyk, aby wsiąść")))
        assertNull(i.find(TextFold.bytes("Serce")))
    }

    @Test fun subtitleIsSpokenOnceWhileItStaysAndMoves() {
        val t = SubtitleTracker(index("Cisnąć go tam!", "Wynoś się stąd, ale już!"))
        assertEquals(listOf(0), t.say("Cisnąć go tam!"))
        assertEquals(emptyList<Int>(), t.say("Cisnąć go tam!"))
        assertEquals(listOf(1), t.say("Cisnąć go tam!", "Wynoś się stąd, ale już!"))
        assertEquals(emptyList<Int>(), t.say("Wynoś się stąd, ale już!"))
    }

    @Test fun wrappedSubtitleIsOneLine() {
        val t = SubtitleTracker(index("Lubisz tego SUV-a?", "Lubisz tego SUV-a? Ja tam wolę furgonetki, łatwiej załadować", "Łatwiej go załadować"))
        assertEquals(listOf(1), t.say("Lubisz tego SUV-a? Ja tam wolę", "furgonetki, łatwiej załadować"))
        // One frame where only the second row was read must not trigger a look-alike.
        assertEquals(emptyList<Int>(), t.say("łatwiej załadować"))
    }

    @Test fun shortDropoutDoesNotRepeatButLaterReturnDoes() {
        val t = SubtitleTracker(index("Au, kurwa!"), forgetFrames = 5)
        assertEquals(listOf(0), t.say("Au, kurwa!"))
        repeat(5) { t.say() }
        assertEquals(emptyList<Int>(), t.say("Au, kurwa!"))
        repeat(6) { t.say() }
        assertEquals(listOf(0), t.say("Au, kurwa!"))
    }

    @Test fun uncertainReadNeedsTwoFrames() {
        val t = SubtitleTracker(index("Dobra, lećmy do punktu zrzutu"))
        assertEquals(emptyList<Int>(), t.say("Dobr, lecmy do puktu zrzulu"))
        assertEquals(listOf(0), t.say("Dobr, lecmy do puktu zrzulu"))
    }

    @Test fun startRatioEqualsRatioOfTheShortenedQuery() {
        val rnd = kotlin.random.Random(4)
        fun word(n: Int) = ByteArray(n) { "abc de"[rnd.nextInt(6)].code.toByte() }
        repeat(2000) {
            val q = word(rnd.nextInt(1, 200)); val t = word(rnd.nextInt(1, 200)); val n = rnd.nextInt(1, q.size + 1)
            val s = Similarity(q); s.ratio(t)
            val lcs = Similarity(q.copyOf(n)).ratio(t) * (n + t.size) / 200
            assertEquals(100 * lcs / n, s.startRatio(n), 1e-6)
        }
    }

    @Test fun lineStoredWithoutItsEndIsCertainAtOnce() {
        val t = SubtitleTracker(index("Jay, muszę coś sprawdzić. Widzimy się za chwi", "Serio?"))
        assertEquals(listOf(0), t.say("Jay, muszę coś sprawdzić.", "Widzimy się za chwileczkę, dobra?"))
        assertEquals(emptyList<Int>(), t.say("Jay, muszę coś sprawdzić.", "Widzimy się za chwileczkę, dobra?"))
        assertEquals(emptyList<Int>(), t.say("Widzimy się za chwileczkę, dobra?"))
    }

    @Test fun cutLineDoesNotSwallowTheSubtitleBelowIt() {
        val t = SubtitleTracker(index("Mam cię stąd wydostać, więc rusz si", "Zostaw mnie!"))
        assertEquals(listOf(0, 1), t.say("Mam cię stąd wydostać, więc rusz się!", "Zostaw mnie!"))
    }

    @Test fun completeAndLongerLinesWinOverCutOnes() {
        fun best(q: String, vararg l: String) = index(*l).find(TextFold.bytes(q))?.line
        assertEquals(1, best("Spokojnie. Mam cię stąd wydostać.", "Spokojnie. Mam cię stąd wydos", "Spokojnie. Mam cię stąd wydostać."))
        assertEquals(1, best("Spokojnie. Mam cię stąd wydostać.", "Spokojnie. Mam cię stąd wydos", "Spokojnie. Mam cię stąd wydosta"))
        // Short or complete lines are never treated as the start of something longer.
        assertNull(best("Nie wiem, gdzie on teraz jest", "Nie wiem, gdzie"))
        assertNull(best("Drugi raz tego nie powiem! Gliny tu jadą.", "Drugi raz tego nie powiem!"))
    }

    @Test fun speakerNameIsIgnoredButKeptWhenPartOfTheLine() {
        val t = SubtitleTracker(index("Jest nadajnik, bierz go.", "Mówię poważnie: przestań, bo wezwę policję"))
        assertEquals(listOf(0), t.say("Jason: Jest nadajnik, bierz go."))
        assertEquals(listOf(1), t.say("Mówię poważnie: przestań, bo wezwę policję"))
    }

    @Test fun regionIsPlacedInsideTheFrame() {
        val frame = Box(100f, 50f, 1100f, 550f)
        assertEquals(Box(350f, 300f, 850f, 550f), Box(0.25f, 0.5f, 0.75f, 1f).within(frame))
        assertEquals(Box(0f, 0.7f, 0.6f, 1f), Box(0.05f, 0.8f, 0.5f, 0.95f).grown(0.1f).run { Box(left, top, right, bottom) })
    }

    @Test fun rowsAreJoinedOrderedAndFilteredByBand() {
        fun l(t: String, x: Int, y: Int, w: Int) = OcrLine(t, Box(x.toFloat(), y.toFloat(), (x + w).toFloat(), y + 20f))
        val rows = Layout.rows(
            listOf(l("drugi", 400, 40, 200), l("świecie", 520, 12, 100), l("Witaj", 400, 10, 100), l("HUD", 0, 80, 60)),
            1000, listOf(Band(0.4f, 0.2f)),
        )
        assertEquals(listOf("Witaj świecie", "drugi"), rows)
    }

    private fun pack(file: File, clips: Int, stored: Boolean = true) {
        ZipOutputStream(file.outputStream().buffered()).use { z ->
            fun put(n: String, d: ByteArray, store: Boolean) {
                z.putNextEntry(ZipEntry(n).apply {
                    if (store) { method = ZipEntry.STORED; size = d.size.toLong(); crc = CRC32().apply { update(d) }.value }
                }); z.write(d); z.closeEntry()
            }
            put("manifest.json", """{"name":"Test","version":"1.2"}""".toByteArray(), false)
            put("preset.json", """{"rois":[{"rect":{"x":0.25,"y":0.75,"width":0.5,"height":0.2},"center_line_filter":{"bands":[{"start_ratio":0.4,"width_ratio":0.2,"enabled":true}]},"multi_line":{"forget_frames":7}}]}""".toByteArray(), false)
            put("settings.json", """{"ocr":{"capture_interval":300}}""".toByteArray(), false)
            put("subtitles.json", (0..clips).joinToString(",", """{"entries":[""", "]}") { """{"id":"s_$it","text":"Linia $it ż"}""" }.toByteArray(), false)
            for (i in 0 until clips) put("audio/s_$i.opus", "clip$i".toByteArray(), stored)
        }
    }

    @Test fun packRoundTripIncludingZip64() {
        for (clips in listOf(3, 70_000)) { // more than 65 535 entries forces zip64
            val zip = File.createTempFile("pack", ".zip"); val idx = File.createTempFile("pack", ".idx")
            pack(zip, clips)
            RandomAccessFile(zip, "r").channel.use { ch ->
                PackFile.buildIndex(ch, idx)
                val (info, index) = PackFile.readIndex(idx)
                assertEquals(PackInfo("Test", "1.2", listOf(Region(Box(0.25f, 0.75f, 0.75f, 0.95f), listOf(Band(0.4f, 0.2f)))), true, 300, 7), info)
                assertEquals(clips + 1, index.size)
                assertTrue(!index.hasClip(clips))
                for (i in listOf(0, 1, clips - 1)) {
                    val at = PackFile.clipDataOffset(ch, index.clipHeaderOffset(i))
                    val b = java.nio.ByteBuffer.allocate(index.clipSize(i)); ch.read(b, at)
                    assertArrayEquals("clip$i".toByteArray(), b.array())
                    assertEquals("Linia $i ż", index.text(i))
                }
            }
            zip.delete(); idx.delete()
        }
    }

    @Test fun incompletePackIsRefused() {
        val zip = File.createTempFile("pack", ".zip"); val idx = File(zip.path + ".idx")
        pack(zip, 50)
        RandomAccessFile(zip, "rw").use { it.setLength(it.length() / 2) }
        RandomAccessFile(zip, "r").channel.use { ch -> assertThrows(BadPackException::class.java) { PackFile.buildIndex(ch, idx) } }
        assertTrue(!idx.exists())
        zip.delete()
    }
}
