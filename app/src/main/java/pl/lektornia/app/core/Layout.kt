package pl.lektornia.app.core

import kotlin.math.abs

data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top

    fun clipped() = Box(left.coerceIn(0f, 1f), top.coerceIn(0f, 1f), right.coerceIn(0f, 1f), bottom.coerceIn(0f, 1f))
    fun grown(by: Float) = Box(left - by, top - by, right + by, bottom + by).clipped()
    /** This box, given in fractions of [frame], expressed in the units of [frame]. */
    fun within(frame: Box) = Box(
        frame.left + left * frame.width, frame.top + top * frame.height,
        frame.left + right * frame.width, frame.top + bottom * frame.height,
    )
}

data class Band(val start: Float, val width: Float)

data class OcrLine(val text: String, val box: Box)

object Layout {
    /** Joins OCR pieces that sit on the same row, orders rows top to bottom, drops rows off-centre. */
    fun rows(pieces: List<OcrLine>, imageWidth: Int, bands: List<Band>): List<String> {
        val rows = ArrayList<MutableList<OcrLine>>()
        for (p in pieces.sortedBy { it.box.top + it.box.bottom }) {
            val mid = (p.box.top + p.box.bottom) / 2
            val row = rows.lastOrNull()?.takeIf { r ->
                val b = r[0].box
                abs(mid - (b.top + b.bottom) / 2) < 0.5f * minOf(b.height, p.box.height)
            }
            if (row != null) row += p else rows += mutableListOf(p)
        }
        return rows.filter { row ->
            bands.isEmpty() || bands.any { b ->
                val from = b.start * imageWidth
                val to = from + b.width * imageWidth
                row.minOf { it.box.left } <= to && row.maxOf { it.box.right } >= from
            }
        }.map { row -> row.sortedBy { it.box.left }.joinToString(" ") { it.text } }
    }
}
