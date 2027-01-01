package pl.lektornia.app.dub

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import pl.lektornia.app.core.Box
import pl.lektornia.app.core.OcrLine
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** On-device text recognition. Nothing leaves the phone. */
class TextReader {
    private val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    /** Reads one part of [bitmap], enlarged by [scale]. Boxes are in pixels of the enlarged part. */
    suspend fun read(bitmap: Bitmap, x: Int, y: Int, w: Int, h: Int, scale: Float): List<OcrLine> {
        // Always a copy: the caller reuses the frame while recognition may still be running.
        val image = Bitmap.createBitmap((w * scale).toInt(), (h * scale).toInt(), Bitmap.Config.ARGB_8888)
        Canvas(image).drawBitmap(bitmap, Rect(x, y, x + w, y + h), Rect(0, 0, image.width, image.height), SMOOTH)
        val text = suspendCancellableCoroutine { c ->
            client.process(InputImage.fromBitmap(image, 0))
                .addOnSuccessListener { c.resume(it) }
                .addOnFailureListener { c.resumeWithException(it) }
        }
        return text.textBlocks.flatMap { it.lines }.mapNotNull { l ->
            val b = l.boundingBox ?: return@mapNotNull null
            if (l.confidence in 0.01f..MIN_CONFIDENCE) return@mapNotNull null
            OcrLine(l.text, Box(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat()))
        }
    }

    fun close() = client.close()

    private companion object {
        val SMOOTH = Paint(Paint.FILTER_BITMAP_FLAG)
        const val MIN_CONFIDENCE = 0.3f
    }
}
