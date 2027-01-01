package pl.lektornia.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import kotlin.random.Random

/** Runs against the real GTA VI pack when GTA6_PACK points to the zip; skipped otherwise. */
class RealPackTest {
    @Test fun realPack() {
        val path = System.getenv("GTA6_PACK")
        assumeTrue(path != null && File(path).exists())
        val idx = File.createTempFile("gta6", ".idx")
        RandomAccessFile(path, "r").channel.use { ch ->
            var t = System.nanoTime()
            fun lap(what: String) { println("$what: ${(System.nanoTime() - t) / 1_000_000} ms"); t = System.nanoTime() }
            PackFile.buildIndex(ch, idx); lap("build index")
            val (info, index) = PackFile.readIndex(idx); lap("load index (${idx.length() shr 20} MB)")
            println(info)
            assertEquals(396_132, index.size)
            assertEquals(331, (0 until index.size).count { !index.hasClip(it) })
            val rnd = Random(5)
            val sample = List(150) { rnd.nextInt(index.size) }
            for (i in sample.filter(index::hasClip)) {
                val b = ByteBuffer.allocate(4)
                ch.read(b, PackFile.clipDataOffset(ch, index.clipHeaderOffset(i)))
                assertEquals("OggS", String(b.array()))
            }
            lap("check 150 clips")
            var right = 0; var asked = 0
            for (i in sample.filter { index.foldedText(it).size >= 8 }) {
                val noisy = index.foldedText(i).map { if (rnd.nextInt(100) < 5) 'x'.code.toByte() else it }.toByteArray()
                asked++
                val m = index.find(noisy)
                if (m != null && index.foldedText(m.line).contentEquals(index.foldedText(i))) right++
            }
            lap("$asked noisy lookups, $right right")
            assertTrue(right >= asked * 0.95)
        }
        idx.delete()
    }
}
