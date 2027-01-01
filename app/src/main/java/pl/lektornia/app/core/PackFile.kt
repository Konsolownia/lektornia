package pl.lektornia.app.core

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.stream.JsonReader
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/** A part of the picture with subtitles, in fractions of the game picture. */
data class Region(val box: Box, val bands: List<Band> = emptyList())

/** Settings the pack author ships with the pack. */
data class PackInfo(
    val name: String,
    val version: String,
    val regions: List<Region>,
    /** False for packs made only for the PC plugin: [regions] is then a general guess. */
    val tunedRegion: Boolean,
    val captureIntervalMs: Int,
    val forgetFrames: Int,
)

class BadPackException(message: String) : IOException(message)

/**
 * Reads a GameReader 2.0 voice pack in place. The 3 GB zip is never unpacked: clips are stored
 * uncompressed, so remembering where each one starts is enough to play it.
 */
object PackFile {
    private const val MAGIC = 0x4c4b5401
    private const val LOCAL_HEADER = 30

    /** Scans the zip once and writes a compact index to [target]. */
    fun buildIndex(zip: FileChannel, target: File, onProgress: (Float) -> Unit = {}): PackInfo {
        val dir = readDirectory(zip)
        fun json(name: String): InputStream =
            openEntry(zip, dir.files[name] ?: throw BadPackException("$name is missing"))
        fun obj(name: String): JsonObject =
            json(name).reader().use { JsonParser.parseReader(it).asJsonObject }

        onProgress(0.2f)
        val info = parseInfo(
            obj("manifest.json"),
            if ("preset.json" in dir.files) obj("preset.json") else null,
            if ("settings.json" in dir.files) obj("settings.json") else JsonObject(),
        )

        val folded = ByteArrayOutputStream(16 shl 20)
        val original = ByteArrayOutputStream(16 shl 20)
        val foldedStart = IntList()
        val originalStart = IntList()
        val headers = LongList()
        val sizes = IntList()
        JsonReader(json("subtitles.json").bufferedReader()).use { r ->
            r.beginObject()
            while (r.hasNext()) {
                if (r.nextName() != "entries") { r.skipValue(); continue }
                r.beginArray()
                while (r.hasNext()) {
                    var id = ""
                    var text = ""
                    r.beginObject()
                    while (r.hasNext()) when (r.nextName()) {
                        "id" -> id = r.nextString()
                        "text" -> text = r.nextString()
                        else -> r.skipValue()
                    }
                    r.endObject()
                    foldedStart += folded.size()
                    originalStart += original.size()
                    folded.write(TextFold.bytes(text))
                    original.write(text.toByteArray())
                    val slot = dir.clips.find(hash(id.toByteArray()))
                    headers += if (slot < 0) -1L else dir.clips.offsets[slot]
                    sizes += if (slot < 0) 0 else dir.clips.sizes[slot]
                    if (sizes.count % 20_000 == 0) {
                        onProgress(0.2f + 0.7f * sizes.count / maxOf(dir.clips.count, sizes.count))
                    }
                }
                r.endArray()
            }
            r.endObject()
        }
        foldedStart += folded.size()
        originalStart += original.size()
        if (sizes.count == 0) throw BadPackException("The pack has no subtitles")
        if ((0 until headers.count).none { headers.data[it] >= 0 }) throw BadPackException("The pack has no audio clips")

        val tmp = File(target.path + ".tmp")
        DataOutputStream(BufferedOutputStream(tmp.outputStream(), 1 shl 16)).use { o ->
            o.writeInt(MAGIC)
            writeInfo(o, info)
            o.writeInt(sizes.count)
            writeBytes(o, folded.toByteArray())
            writeInts(o, foldedStart)
            writeBytes(o, original.toByteArray())
            writeInts(o, originalStart)
            writeInts(o, sizes)
            val b = ByteBuffer.allocate(headers.count * 8)
            for (i in 0 until headers.count) b.putLong(headers.data[i])
            o.write(b.array())
        }
        target.delete()
        if (!tmp.renameTo(target)) throw IOException("Cannot write ${target.name}")
        onProgress(1f)
        return info
    }

    fun readInfo(file: File): PackInfo? = try {
        DataInputStream(file.inputStream().buffered()).use { if (it.readInt() == MAGIC) readInfo(it) else null }
    } catch (_: IOException) { null }

    fun readIndex(file: File): Pair<PackInfo, LineIndex> =
        DataInputStream(file.inputStream().buffered(1 shl 16)).use { i ->
            if (i.readInt() != MAGIC) throw BadPackException("Unknown index version")
            val info = readInfo(i)
            val n = i.readInt()
            val folded = readBytes(i)
            val foldedStart = readInts(i, n + 1)
            val original = readBytes(i)
            val originalStart = readInts(i, n + 1)
            val sizes = readInts(i, n)
            val b = ByteBuffer.wrap(ByteArray(n * 8).also(i::readFully))
            val headers = LongArray(n) { b.getLong() }
            info to LineIndex(folded, foldedStart, original, originalStart, headers, sizes)
        }

    /** Where the clip's own bytes begin, given the position of its header. */
    fun clipDataOffset(zip: FileChannel, header: Long): Long {
        val b = read(zip, header, LOCAL_HEADER)
        if (b.getInt(0) != 0x04034b50) throw BadPackException("The pack file changed or is damaged")
        return header + LOCAL_HEADER + u16(b, 26) + u16(b, 28)
    }

    // --- zip reading -------------------------------------------------------------------------

    private class Entry(val header: Long, val packed: Long, val method: Int)
    private class Directory(val files: Map<String, Entry>, val clips: ClipTable)

    /** Name hash -> clip position. Open addressing, because 396 000 map nodes would be wasteful. */
    private class ClipTable(capacity: Int) {
        private val mask = Integer.highestOneBit(maxOf(capacity, 8) * 2) * 2 - 1
        private val keys = LongArray(mask + 1)
        val offsets = LongArray(mask + 1) { -1L }
        val sizes = IntArray(mask + 1)
        var count = 0

        private fun slot(key: Long): Int {
            var i = (key xor (key ushr 32)).toInt() and mask
            while (offsets[i] >= 0 && keys[i] != key) i = (i + 1) and mask
            return i
        }
        fun put(key: Long, offset: Long, size: Int) {
            val i = slot(key)
            if (offsets[i] < 0) count++
            keys[i] = key; offsets[i] = offset; sizes[i] = size
        }
        fun find(key: Long): Int = slot(key).let { if (offsets[it] < 0) -1 else it }
    }

    private fun readDirectory(zip: FileChannel): Directory {
        val tailSize = minOf(zip.size(), 65_557L).toInt()
        val tail = read(zip, zip.size() - tailSize, tailSize)
        val end = (tailSize - 22 downTo 0).firstOrNull { tail.getInt(it) == 0x06054b50 }
            ?: throw BadPackException("Not a complete zip file")
        var count = u16(tail, end + 10).toLong()
        var size = u32(tail, end + 12)
        var start = u32(tail, end + 16)
        if (count == 0xffffL || size == 0xffffffffL || start == 0xffffffffL) {
            val locator = end - 20
            if (locator < 0 || tail.getInt(locator) != 0x07064b50) throw BadPackException("Damaged zip64 file")
            val e = read(zip, tail.getLong(locator + 8), 56)
            if (e.getInt(0) != 0x06064b50) throw BadPackException("Damaged zip64 file")
            count = e.getLong(32); size = e.getLong(40); start = e.getLong(48)
        }
        if (start < 0 || size < 0 || start + size > zip.size() || size > Int.MAX_VALUE || count > 5_000_000) {
            throw BadPackException("Damaged zip directory")
        }

        val b = zip.map(FileChannel.MapMode.READ_ONLY, start, size).order(ByteOrder.LITTLE_ENDIAN)
        val files = HashMap<String, Entry>()
        val clips = ClipTable(count.toInt())
        var p = 0
        repeat(count.toInt()) {
            if (p + 46 > size || b.getInt(p) != 0x02014b50) throw BadPackException("Damaged zip directory")
            val method = u16(b, p + 10)
            var packed = u32(b, p + 20)
            val full = u32(b, p + 24)
            val nameLen = u16(b, p + 28)
            val extraLen = u16(b, p + 30)
            var header = u32(b, p + 42)
            if (packed == 0xffffffffL || full == 0xffffffffL || header == 0xffffffffL) {
                var x = p + 46 + nameLen
                val xEnd = x + extraLen
                while (x + 4 <= xEnd) {
                    val len = u16(b, x + 2)
                    if (u16(b, x) == 1) {
                        var q = x + 4
                        if (full == 0xffffffffL) q += 8
                        if (packed == 0xffffffffL) { packed = b.getLong(q); q += 8 }
                        if (header == 0xffffffffL) header = b.getLong(q)
                    }
                    x += 4 + len
                }
            }
            val name = ByteArray(nameLen) { i -> b.get(p + 46 + i) }
            if (startsWith(name, "audio/")) {
                val dot = name.lastIndexOf('.'.code.toByte())
                if (dot > 6) {
                    if (method != 0) throw BadPackException("Compressed clips are not supported")
                    clips.put(hash(name.copyOfRange(6, dot)), header, packed.toInt())
                }
            } else {
                files[String(name)] = Entry(header, packed, method)
            }
            p += 46 + nameLen + extraLen + u16(b, p + 32)
        }
        return Directory(files, clips)
    }

    private fun openEntry(zip: FileChannel, e: Entry): InputStream {
        val raw = ChannelStream(zip, clipDataOffset(zip, e.header), e.packed)
        return when (e.method) {
            0 -> raw
            8 -> InflaterInputStream(raw, Inflater(true), 1 shl 16)
            else -> throw BadPackException("Unsupported zip compression ${e.method}")
        }
    }

    private class ChannelStream(val ch: FileChannel, var pos: Long, var left: Long) : InputStream() {
        override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 255 }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) return -1
            val n = ch.read(ByteBuffer.wrap(b, off, minOf(len.toLong(), left).toInt()), pos)
            if (n > 0) { pos += n; left -= n }
            return n
        }
    }

    private fun read(ch: FileChannel, at: Long, n: Int): ByteBuffer {
        val b = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN)
        while (b.hasRemaining()) if (ch.read(b, at + b.position()) < 0) throw EOFException("Unexpected end of the pack")
        return b
    }

    private fun u16(b: ByteBuffer, at: Int) = b.getShort(at).toInt() and 0xffff
    private fun u32(b: ByteBuffer, at: Int) = b.getInt(at).toLong() and 0xffffffffL
    private fun startsWith(b: ByteArray, s: String) = b.size > s.length && s.indices.all { b[it] == s[it].code.toByte() }
    private fun hash(b: ByteArray): Long {
        var h = -3750763034362895579L
        for (x in b) h = (h xor (x.toLong() and 255)) * 1099511628211L
        return h
    }

    // --- pack settings -----------------------------------------------------------------------

    private fun parseInfo(manifest: JsonObject, preset: JsonObject?, settings: JsonObject): PackInfo {
        val rois = preset?.getAsJsonArray("rois")?.map { it.asJsonObject }.orEmpty()
        val regions = rois.mapNotNull { roi ->
            val r = roi.child("rect") ?: return@mapNotNull null
            fun f(k: String) = r.get(k).asFloat
            val bands = roi.child("center_line_filter")?.getAsJsonArray("bands")?.map { it.asJsonObject }
                ?.filter { it.get("enabled")?.asBoolean != false }
                ?.map { Band(it.get("start_ratio").asFloat, it.get("width_ratio").asFloat) }.orEmpty()
            Region(Box(f("x"), f("y"), f("x") + f("width"), f("y") + f("height")).clipped(), bands)
        }
        return PackInfo(
            name = manifest.get("name").asString,
            version = manifest.get("version").asString,
            regions = regions.ifEmpty { listOf(Region(Box(0.1f, 0.68f, 0.9f, 0.98f))) },
            tunedRegion = regions.isNotEmpty(),
            captureIntervalMs = (settings.child("ocr")?.get("capture_interval")?.asInt ?: 250).coerceIn(100, 1000),
            forgetFrames = (rois.firstOrNull()?.child("multi_line")?.get("forget_frames")?.asInt ?: 5).coerceIn(1, 40),
        )
    }

    private fun JsonObject.child(k: String): JsonObject? = get(k)?.takeIf { it.isJsonObject }?.asJsonObject

    // --- index file --------------------------------------------------------------------------

    private fun writeInfo(o: DataOutputStream, i: PackInfo) {
        o.writeUTF(i.name); o.writeUTF(i.version)
        o.writeInt(i.regions.size)
        for (r in i.regions) {
            with(r.box) { o.writeFloat(left); o.writeFloat(top); o.writeFloat(right); o.writeFloat(bottom) }
            o.writeInt(r.bands.size)
            r.bands.forEach { o.writeFloat(it.start); o.writeFloat(it.width) }
        }
        o.writeBoolean(i.tunedRegion)
        o.writeInt(i.captureIntervalMs); o.writeInt(i.forgetFrames)
    }

    private fun readInfo(i: DataInputStream) = PackInfo(
        i.readUTF(), i.readUTF(),
        List(i.readInt()) {
            Region(
                Box(i.readFloat(), i.readFloat(), i.readFloat(), i.readFloat()),
                List(i.readInt()) { Band(i.readFloat(), i.readFloat()) },
            )
        },
        i.readBoolean(), i.readInt(), i.readInt(),
    )

    private fun writeBytes(o: DataOutputStream, b: ByteArray) { o.writeInt(b.size); o.write(b) }
    private fun readBytes(i: DataInputStream) = ByteArray(i.readInt()).also(i::readFully)
    private fun writeInts(o: DataOutputStream, l: IntList) {
        val b = ByteBuffer.allocate(l.count * 4)
        for (k in 0 until l.count) b.putInt(l.data[k])
        o.write(b.array())
    }
    private fun readInts(i: DataInputStream, n: Int): IntArray {
        val b = ByteBuffer.wrap(ByteArray(n * 4).also(i::readFully))
        return IntArray(n) { b.getInt() }
    }

    private class IntList { var data = IntArray(1 shl 16); var count = 0
        operator fun plusAssign(v: Int) { if (count == data.size) data = data.copyOf(count * 2); data[count++] = v } }
    private class LongList { var data = LongArray(1 shl 16); var count = 0
        operator fun plusAssign(v: Long) { if (count == data.size) data = data.copyOf(count * 2); data[count++] = v } }
}
